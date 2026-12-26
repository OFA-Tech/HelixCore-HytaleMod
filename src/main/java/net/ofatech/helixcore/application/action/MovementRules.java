package net.ofatech.helixcore.application.action;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** The numbers of ropes, flight and telekinesis; speeds are blocks per second. */
public final class MovementRules {

    private static final double HARD_LANDING = 14;
    private static final double BREAKING_SPEED = 8;
    private static final double ROPE_STIFFNESS = 6;
    private static final double HOLD_STIFFNESS = 8;
    private static final double HOLD_SPEED = 30;
    private static final double HOLD_BREAKS = 40;
    private static final double FLICK_GAIN = 1.15;
    private static final double FLICK_CAP = 45;
    private static final double IMPACT_SPEED = 12;
    private static final long IMPACT_WINDOW_MILLIS = 3000;

    private MovementRules() {}

    /**
     * Whether a push, a rope or a hold may move this body.
     *
     * @param player the body's player; {@code null} for a creature
     */
    public static boolean movable(UUID player, Predicate<UUID> frozen) {
        return player == null || !frozen.test(player);
    }

    /**
     * Whether telekinesis takes what the player looks at.
     *
     * @param other the target's player; {@code null} for a creature
     */
    public static boolean grabs(boolean found, boolean self, UUID holder, UUID other, BiPredicate<UUID, UUID> spared) {
        return found && !self && (other == null || !spared.test(holder, other));
    }

    public static boolean hardLanding(double fallSpeed, double landingRadius) {
        return fallSpeed >= HARD_LANDING && landingRadius > 0;
    }

    public static boolean breaks(boolean breaksBlocks, double speed) {
        return breaksBlocks && speed >= BREAKING_SPEED;
    }

    /** The 3x3x3 blocks around a cell, each as x, y, z. */
    public static List<int[]> around(int x, int y, int z) {
        List<int[]> blocks = new ArrayList<>(27);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    blocks.add(new int[] {x + dx, y + dy, z + dz});
                }
            }
        }
        return blocks;
    }

    /**
     * @param away the speed away from the anchor
     * @return how much speed to take away along that line; empty while the rope is slack
     */
    public static OptionalDouble ropePull(double distance, double length, double away) {
        if (distance <= length || distance == 0) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(Math.max(0, away) + (distance - length) * ROPE_STIFFNESS);
    }

    /** Whether something held has fallen too far behind to stay held. */
    public static boolean holdBroken(double lag) {
        return lag > HOLD_BREAKS;
    }

    /** What to multiply the way to the held point by, to get the speed towards it. */
    public static double holdFactor(double lag) {
        return lag * HOLD_STIFFNESS > HOLD_SPEED ? HOLD_SPEED / lag : HOLD_STIFFNESS;
    }

    /**
     * @param aim how fast the aim moved on letting go
     * @param plain how fast the plain throw is
     * @return what to multiply the aim's speed by; 0 when the plain throw is as hard
     */
    public static double flickFactor(double aim, double plain) {
        if (aim * FLICK_GAIN <= plain) {
            return 0;
        }
        return aim * FLICK_GAIN > FLICK_CAP ? FLICK_CAP / aim : FLICK_GAIN;
    }

    public static boolean hurtsOnImpact(double speed) {
        return speed >= IMPACT_SPEED;
    }

    /** Whether a thrown thing is no longer watched. */
    public static boolean throwOver(long flownMillis) {
        return flownMillis > IMPACT_WINDOW_MILLIS;
    }

    /** Whether a thrown thing was stopped short; its first moments are the throw taking hold. */
    public static boolean stopped(long flownMillis, double moved, double seconds, double thrownSpeed) {
        return seconds > 0 && flownMillis >= 250 && moved / seconds <= thrownSpeed * 0.35;
    }

    public static double impactDamage(double thrownSpeed) {
        return 4 + thrownSpeed * 0.45;
    }
}
