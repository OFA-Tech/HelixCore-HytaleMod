package net.ofatech.helixcore.application.tribe;

import java.util.Set;

/**
 * The game ends a night's sleep by playing {@code Wake} over {@code Sleep}. A body without that animation, such as the
 * player's, is left lying, so the pose has to be taken off it.
 */
public final class SleepPose {

    private SleepPose() {}

    /**
     * @param state the creature's state, as the game names it
     * @param posed the animation it shows as its status, or null
     * @param animations those its body has
     */
    public static boolean stuck(String state, String posed, Set<String> animations) {
        return "Sleep".equals(posed)
                && !state.equals("Sleep")
                && !state.startsWith("Sleep.")
                && !animations.contains("Wake");
    }
}
