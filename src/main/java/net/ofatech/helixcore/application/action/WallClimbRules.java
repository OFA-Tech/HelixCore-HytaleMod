package net.ofatech.helixcore.application.action;

import java.util.Optional;

/** What wall climbing decides, apart from reading the game. */
public final class WallClimbRules {

    private static final double[] PROBES = {0.4, 0.75, 1.1};
    // Extra look angles, so the player need not face the wall exactly.
    private static final double[] YAW_OFFSETS = {0.0, 0.28, -0.28};
    private static final float UP = 7.0f;
    private static final float UP_JUMPING = 9.0f;
    private static final float DOWN = -4.0f;

    /** Whether a block is a full solid one. */
    @FunctionalInterface
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    public record Way(double x, double z) {}

    public record Climb(boolean stick, boolean up, boolean down) {}

    private WallClimbRules() {}

    /**
     * @param pressing whether the player is trying to move or jump
     * @param offGround whether the player is in the air or already on something
     */
    public static Climb climb(boolean wall, boolean pressing, boolean offGround, boolean crouching) {
        boolean onWall = wall && (pressing || offGround);
        boolean up = onWall && pressing && !crouching;
        boolean down = onWall && crouching;
        return new Climb(onWall && !up && !down, up, down);
    }

    public static float vertical(boolean jumping, boolean down) {
        return jumping ? UP_JUMPING : down ? DOWN : UP;
    }

    /** The way to the wall the player looks at, from their feet at x, y, z. */
    public static Optional<Way> wall(double x, double y, double z, double yaw, Solid solid) {
        int ownX = (int) Math.floor(x);
        int ownZ = (int) Math.floor(z);
        int feet = (int) Math.floor(y);
        int head = (int) Math.floor(y + 1.6);
        for (double offset : YAW_OFFSETS) {
            double dirX = -Math.sin(yaw + offset);
            double dirZ = -Math.cos(yaw + offset);
            for (double distance : PROBES) {
                int atX = (int) Math.floor(x + dirX * distance);
                int atZ = (int) Math.floor(z + dirZ * distance);
                for (int atY = feet; atY <= head; atY++) {
                    // The floor is not a wall: skip a height where the player's own cell is solid.
                    if (!solid.at(ownX, atY, ownZ) && solid.at(atX, atY, atZ)) {
                        return Optional.of(new Way(dirX, dirZ));
                    }
                }
            }
        }
        return Optional.empty();
    }

    /**
     * The flight mode a player gets back on leaving a wall.
     *
     * @param mayFly whether they may fly for another reason
     * @param normal the game's default for them
     */
    public static <M> M released(boolean mayFly, M normal, M forced, M allowed, M disabled) {
        if (mayFly) {
            return allowed;
        }
        return normal == forced ? disabled : normal;
    }
}
