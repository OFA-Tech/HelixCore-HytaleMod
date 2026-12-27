package net.ofatech.helixcore.application.summon;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Measures how fast ridden creatures go, so that real numbers can be read from a game before any limit is thought of.
 * It only writes one log line for each ride. Up and down is left out, so a fall does not count.
 */
public final class RideSpeeds {

    private static final long SECOND = 1_000_000_000L;
    private static final long OVER_AFTER = 5 * SECOND;
    private static final int LEAST_SECONDS = 3;

    private record Ride(
            UUID rider,
            String kind,
            String world,
            long teleport,
            double x,
            double z,
            long began,
            long seen,
            long measured,
            double fastest) {}

    private final Map<UUID, Ride> rides = new HashMap<>();
    private final Consumer<String> log;

    public RideSpeeds(Consumer<String> log) {
        this.log = log;
    }

    /**
     * @param teleport anything that changes when the rider or the creature is teleported
     */
    public synchronized void seen(
            UUID body, UUID rider, String kind, String world, long teleport, double x, double z, long nanos) {
        Ride last = rides.get(body);
        if (last != null && (!last.rider().equals(rider) || nanos - last.seen() > OVER_AFTER)) {
            end(rides.remove(body));
            last = null;
        }
        if (last == null) {
            rides.put(body, new Ride(rider, kind, world, teleport, x, z, nanos, nanos, 0, 0));
            return;
        }
        long passed = nanos - last.seen();
        if (passed < SECOND / 2) {
            return;
        }
        boolean counts =
                last.seen() - last.began() >= SECOND && last.world().equals(world) && last.teleport() == teleport;
        double speed = counts ? Math.hypot(x - last.x(), z - last.z()) * SECOND / passed : 0;
        rides.put(
                body,
                new Ride(
                        rider,
                        kind,
                        world,
                        teleport,
                        x,
                        z,
                        last.began(),
                        nanos,
                        last.measured() + (counts ? passed : 0),
                        Math.max(last.fastest(), speed)));
    }

    /** Ends the rides not seen for a few seconds. */
    public synchronized void sweep(long nanos) {
        rides.values().removeIf(ride -> {
            boolean over = nanos - ride.seen() > OVER_AFTER;
            if (over) {
                end(ride);
            }
            return over;
        });
    }

    private void end(Ride ride) {
        long seconds = Math.round((double) ride.measured() / SECOND);
        if (ride.measured() >= LEAST_SECONDS * SECOND) {
            log.accept(String.format(
                    Locale.ROOT,
                    "Ride ended: %s, %d s, fastest %.1f blocks a second sideways",
                    ride.kind(),
                    seconds,
                    ride.fastest()));
        }
    }
}
