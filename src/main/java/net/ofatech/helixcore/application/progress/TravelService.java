package net.ofatech.helixcore.application.progress;

import java.util.Collection;
import java.util.List;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.TravelApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.LostRefund;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Traveller;

/** The places there are, which of them each player has found, and the journeys between them. */
public final class TravelService implements TravelApi {

    private final Entries<Waypoint> waypoints;
    private final StateStore<Waypoint.State> store;
    private final Traveller traveller;
    private final Energy energy;
    private final BiConsumer<PlayerId, String> signal;
    private final NeedService.Warnings notices;

    /** @param saveable whether a player's progress is being kept; nothing is charged while it is not */
    public void saveable(java.util.function.Predicate<PlayerId> saveable) {
        this.saveable = saveable;
    }

    private volatile java.util.function.Predicate<PlayerId> saveable = player -> true;

    private volatile java.util.function.Consumer<String> log = line -> {};

    /** @param log where a payment that could not be given back is written */
    public void log(java.util.function.Consumer<String> log) {
        this.log = log;
    }

    public TravelService(
            Tables tables,
            StateStore<Waypoint.State> store,
            Traveller traveller,
            Energy energy,
            BiConsumer<PlayerId, String> signal,
            NeedService.Warnings notices) {
        waypoints = new Entries<>(tables, "waypoints", "Places");
        this.store = store;
        this.traveller = traveller;
        this.energy = energy;
        this.signal = signal;
        this.notices = notices;
    }

    private volatile java.util.function.Supplier<Collection<Waypoint.Owned>> owned = java.util.List::of;
    private volatile java.util.function.BiPredicate<String, PlayerId> welcome = (owner, player) -> false;

    /**
     * Adds places that are somebody's, such as the game's warps. They are asked for each time, so one that is
     * made or removed shows at once, and none of them is saved.
     *
     * @param owned the places there are now
     * @param welcome whether a player may use the places of an owner: the owner, their group, their guests
     */
    public void owned(
            java.util.function.Supplier<Collection<Waypoint.Owned>> owned,
            java.util.function.BiPredicate<String, PlayerId> welcome) {
        this.owned = owned;
        this.welcome = welcome;
    }

    // The owner of a place that is somebody's; null for a place of the server.
    private String ownerOf(String waypointId) {
        for (Waypoint.Owned place : owned.get()) {
            if (place.place().id().equals(waypointId)) {
                return place.owner();
            }
        }
        return null;
    }

    private Waypoint find(String waypointId) {
        Waypoint waypoint = waypoints.get(waypointId);
        if (waypoint != null) {
            return waypoint;
        }
        for (Waypoint.Owned place : owned.get()) {
            if (place.place().id().equals(waypointId)) {
                return place.place();
            }
        }
        return null;
    }

    @Override
    public Subscription register(String modId, int priority, Waypoint waypoint) {
        return waypoints.put(modId, priority, waypoint.id(), waypoint);
    }

    /**
     * @return every registered place, in id order
     */
    @Override
    public Collection<Waypoint> registered() {
        TreeMap<String, Waypoint> all = new TreeMap<>(waypoints.all());
        owned.get().forEach(place -> all.putIfAbsent(place.place().id(), place.place()));
        return List.copyOf(all.values());
    }

    /**
     * @return whether a player can travel to a place: it is known to all, or they have found it
     */
    public boolean found(PlayerId player, Waypoint waypoint) {
        if (!waypoints.containsKey(waypoint.id())) {
            String owner = ownerOf(waypoint.id());
            return owner != null && welcome.test(owner, player);
        }
        return known(player, waypoint);
    }

    // Without asking anybody else, so it may be used under the lock.
    private boolean known(PlayerId player, Waypoint waypoint) {
        return waypoint.known() || store.load(player).found().contains(waypoint.id());
    }

    @Override
    public boolean discover(PlayerId player, String waypointId) {
        Waypoint waypoint = waypoints.get(waypointId);
        synchronized (this) {
            if (waypoint == null || known(player, waypoint)) {
                return false;
            }
            store.save(player, store.load(player).with(waypointId));
        }
        notices.post(
                player,
                waypoint.name(),
                Refusals.said(player, Text.key("helixcore.answer.can_travel", "You can travel here from now on.")));
        signal.accept(player, "discover:" + waypointId);
        return true;
    }

    @Override
    public Result<Waypoint> travel(PlayerId player, String waypointId) {
        Waypoint waypoint = waypointId == null ? null : find(waypointId);
        if (waypoint == null) {
            return Result.failure(Error.notFound(
                    "Travel.Unknown",
                    Text.key("helixcore.refusal.travel_unknown", "There is no place {name}.")
                            .with("name", waypointId)));
        }
        if (!found(player, waypoint)) {
            return Result.failure(Error.forbidden(
                    "Travel.NotFound",
                    Text.key("helixcore.refusal.travel_not_found", "You have not found {name} yet.")
                            .with("name", waypoint.name())));
        }
        var held = traveller.held(player);
        if (held.isPresent()) {
            return Result.failure(held.get());
        }
        Cost fee = waypoint.fee().orElse(null);
        if (fee != null && !saveable.test(player)) {
            return Result.failure(Error.conflict(
                    "Travel.NotSaved",
                    Text.key(
                            "helixcore.refusal.progress_not_kept",
                            "Your progress is not being kept, so nothing was taken. Tell an admin.")));
        }
        if (fee != null && !energy.spend(player, fee.resource(), fee.amount())) {
            return Result.failure(Error.conflict(
                    "Travel.Fee",
                    Text.key("helixcore.refusal.travel_fee", "The way to {name} costs {amount} {resource}.")
                            .with("name", waypoint.name(), "amount", (long) fee.amount(), "resource", fee.resource())));
        }
        boolean welcomed = false;
        boolean sent = false;
        try {
            // Asked again: paying can take a while.
            welcomed = found(player, waypoint);
            sent = welcomed && traveller.send(player, waypoint);
        } finally {
            // Paid only for a journey that began.
            if (!sent && fee != null) {
                LostRefund.giveBack(energy, player, fee.resource(), fee.amount(), "a journey to " + waypointId, log);
            }
        }
        if (!welcomed) {
            return Result.failure(Error.forbidden(
                    "Travel.NotFound",
                    Text.key("helixcore.refusal.travel_not_found", "You have not found {name} yet.")
                            .with("name", waypoint.name())));
        }
        if (!sent) {
            return Result.failure(Error.conflict(
                    "Travel.Failed",
                    Text.key("helixcore.refusal.travel_failed", "The way to {name} is closed.")
                            .with("name", waypoint.name())));
        }
        return Result.success(waypoint);
    }
}
