package net.ofatech.helixcore.application.progress;

import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.TravelApi;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Traveller;

/** The places there are, which of them each player has found, and the journeys between them. */
public final class TravelService implements TravelApi {

    private final Map<String, Waypoint> waypoints = new ConcurrentHashMap<>();
    private final StateStore<Waypoint.State> store;
    private final Traveller traveller;
    private final Energy energy;
    private final BiConsumer<PlayerId, String> signal;
    private final NeedService.Warnings notices;

    public TravelService(
            StateStore<Waypoint.State> store,
            Traveller traveller,
            Energy energy,
            BiConsumer<PlayerId, String> signal,
            NeedService.Warnings notices) {
        this.store = store;
        this.traveller = traveller;
        this.energy = energy;
        this.signal = signal;
        this.notices = notices;
    }

    @Override
    public void register(Waypoint waypoint) {
        waypoints.put(waypoint.id(), waypoint);
    }

    /**
     * @return every registered place, in id order
     */
    public Collection<Waypoint> registered() {
        return new TreeMap<>(waypoints).values();
    }

    /**
     * @return whether a player can travel to a place: it is known to all, or they have found it
     */
    public boolean found(PlayerId player, Waypoint waypoint) {
        return waypoint.known() || store.load(player).found().contains(waypoint.id());
    }

    @Override
    public synchronized boolean discover(PlayerId player, String waypointId) {
        Waypoint waypoint = waypoints.get(waypointId);
        if (waypoint == null || found(player, waypoint)) {
            return false;
        }
        store.save(player, store.load(player).with(waypointId));
        notices.post(player, waypoint.name(), "You can travel here from now on.");
        signal.accept(player, "discover:" + waypointId);
        return true;
    }

    @Override
    public Result<Waypoint> travel(PlayerId player, String waypointId) {
        Waypoint waypoint = waypointId == null ? null : waypoints.get(waypointId);
        if (waypoint == null) {
            return Result.failure(Error.notFound("Travel.Unknown", "There is no place " + waypointId + "."));
        }
        if (!found(player, waypoint)) {
            return Result.failure(
                    Error.forbidden("Travel.NotFound", "You have not found " + waypoint.name() + " yet."));
        }
        if (waypoint.fee().isPresent()) {
            Cost fee = waypoint.fee().get();
            if (energy.available(player, fee.resource()) < fee.amount()) {
                return Result.failure(Error.conflict(
                        "Travel.Fee",
                        "The way to " + waypoint.name() + " costs " + (long) fee.amount() + " " + fee.resource()
                                + "."));
            }
        }
        if (!traveller.send(player, waypoint)) {
            return Result.failure(Error.conflict("Travel.Failed", "The way to " + waypoint.name() + " is closed."));
        }
        // Paid only for a journey that began.
        waypoint.fee().ifPresent(fee -> energy.spend(player, fee.resource(), fee.amount()));
        return Result.success(waypoint);
    }
}
