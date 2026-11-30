package net.ofatech.helixcore.application.progress;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.HomesApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.HomeStore;
import net.ofatech.helixcore.domain.ports.Places;

/** The homes there are, who may enter them, and keeping out those who may not. */
public final class HomeService implements HomesApi {

    /** Above zero: the holder cannot stay in another player's home unless invited in. */
    public static final String NEEDS_INVITATION = "helixcore:needs-invitation";

    private static final long TOLD_EVERY_MILLIS = 5000;

    private final Map<UUID, Home> homes = new HashMap<>();
    private final HomeStore store;
    private final Places places;
    private final PowersApi powers;
    private final BiConsumer<PlayerId, String> signal;
    private final NeedService.Warnings notices;
    // The home each player was last seen in, by its owner; and where each last stood outside every home.
    private final Map<PlayerId, UUID> inside = new ConcurrentHashMap<>();
    private final Map<PlayerId, Home.Spot> lastOutside = new ConcurrentHashMap<>();
    private final Map<PlayerId, Long> told = new ConcurrentHashMap<>();

    public HomeService(
            HomeStore store,
            Places places,
            PowersApi powers,
            BiConsumer<PlayerId, String> signal,
            NeedService.Warnings notices) {
        this.store = store;
        this.places = places;
        this.powers = powers;
        this.signal = signal;
        this.notices = notices;
        store.load().forEach(home -> homes.put(home.owner(), home));
    }

    @Override
    public Result<Home> claim(PlayerId player, int radius) {
        if (radius < 2 || radius > 32) {
            return Result.failure(Error.conflict("Homes.Radius", "A home reaches 2 to 32 blocks from its centre."));
        }
        Optional<Home.Spot> at = places.where(player);
        if (at.isEmpty()) {
            return Result.failure(Error.conflict("Homes.NoPlace", "You are nowhere a home can be."));
        }
        synchronized (this) {
            Home before = homes.get(player.value());
            Home home = new Home(
                    player.value(),
                    at.get().world(),
                    Math.floor(at.get().x()) + 0.5,
                    Math.floor(at.get().y()) + 0.5,
                    Math.floor(at.get().z()) + 0.5,
                    radius,
                    before == null ? java.util.Set.of() : before.guests());
            for (Home other : homes.values()) {
                if (!other.owner().equals(player.value()) && other.overlaps(home)) {
                    return Result.failure(Error.conflict("Homes.Taken", "That would reach into someone else's home."));
                }
            }
            homes.put(player.value(), home);
            store.save(List.copyOf(homes.values()));
            return Result.success(home);
        }
    }

    @Override
    public synchronized boolean release(PlayerId player) {
        if (homes.remove(player.value()) == null) {
            return false;
        }
        store.save(List.copyOf(homes.values()));
        return true;
    }

    @Override
    public synchronized boolean invite(PlayerId owner, PlayerId guest, boolean invited) {
        Home home = homes.get(owner.value());
        if (home == null) {
            return false;
        }
        homes.put(owner.value(), home.withGuest(guest.value(), invited));
        store.save(List.copyOf(homes.values()));
        return true;
    }

    @Override
    public synchronized Optional<Home> of(PlayerId player) {
        return Optional.ofNullable(homes.get(player.value()));
    }

    @Override
    public Home.Standing standing(PlayerId player) {
        return places.where(player)
                .flatMap(this::at)
                .map(home -> home.standing(player.value()))
                .orElse(Home.Standing.OUTSIDE);
    }

    private synchronized Optional<Home> at(Home.Spot spot) {
        return homes.values().stream().filter(home -> home.holds(spot)).findFirst();
    }

    /**
     * Called every second for each online player: notices them crossing a threshold, and puts back outside
     * those who need an invitation and have none.
     */
    public void watch(PlayerId player) {
        Optional<Home.Spot> spot = places.where(player);
        if (spot.isEmpty()) {
            return;
        }
        Optional<Home> home = at(spot.get());
        if (home.isEmpty()) {
            lastOutside.put(player, spot.get());
            if (inside.remove(player) != null) {
                signal.accept(player, "home:leave");
            }
            return;
        }
        if (home.get().standing(player.value()) == Home.Standing.UNINVITED
                && powers.trait(player, NEEDS_INVITATION) > 0) {
            // Back to where they last stood outside, if that is still outside; else to the nearest edge.
            Home.Spot back = lastOutside.get(player);
            places.move(
                    player,
                    back != null && at(back).isEmpty() ? back : home.get().outside(spot.get()));
            long now = System.currentTimeMillis();
            Long last = told.get(player);
            if (last == null || now - last > TOLD_EVERY_MILLIS) {
                told.put(player, now);
                notices.post(player, "Threshold", "You have not been invited in.");
                signal.accept(player, "home:refused");
            }
            return;
        }
        if (!home.get().owner().equals(inside.put(player, home.get().owner()))) {
            signal.accept(player, "home:enter");
        }
    }

    /** Drops what is kept in memory for a player who left; their home stays. */
    public void forget(PlayerId player) {
        inside.remove(player);
        lastOutside.remove(player);
        told.remove(player);
    }
}
