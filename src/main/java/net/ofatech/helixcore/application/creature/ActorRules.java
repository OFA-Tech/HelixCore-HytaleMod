package net.ofatech.helixcore.application.creature;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** What is decided about holders of powers, apart from reading the game. */
public final class ActorRules {

    private static final long FIGHT_MILLIS = 6000;

    public record Spot(Object world, double x, double y, double z) {}

    private ActorRules() {}

    public static boolean fighting(long lastHit, long now) {
        return now - lastHit < FIGHT_MILLIS;
    }

    /** Full for a holder with no health to speak of. */
    public static double healthFraction(double health, double max) {
        return max <= 0 ? 1 : health / max;
    }

    /** The part of its full health a hit took, at most all of it. */
    public static double hitPart(double amount, double max) {
        return max <= 0 ? 0 : Math.min(1, amount / max);
    }

    /**
     * @param where a holder's place, or {@code null} if it is in no world
     * @return the others within the radius; another world is never near
     */
    public static Set<UUID> near(Spot middle, Collection<UUID> others, Function<UUID, Spot> where, double radius) {
        Set<UUID> near = new HashSet<>();
        for (UUID other : others) {
            Spot there = where.apply(other);
            if (there != null
                    && there.world() == middle.world()
                    && Math.hypot(Math.hypot(there.x() - middle.x(), there.y() - middle.y()), there.z() - middle.z())
                            <= radius) {
                near.add(other);
            }
        }
        return near;
    }
}
