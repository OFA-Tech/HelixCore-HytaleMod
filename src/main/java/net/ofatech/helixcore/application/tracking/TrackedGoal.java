package net.ofatech.helixcore.application.tracking;

/** The goal a player chose to keep on the screen; empty for none. */
public record TrackedGoal(String goal) {

    public static final TrackedGoal NONE = new TrackedGoal("");

    public TrackedGoal {
        goal = goal == null ? "" : goal;
    }
}
