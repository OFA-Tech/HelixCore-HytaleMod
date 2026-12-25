package net.ofatech.helixcore.application.tracking;

/** One thing a player can keep in sight. {@code target} is 0 when it has no bar. */
public record Goal(String id, String title, String line, int done, int target) {

    /** What the Track button of this goal carries. */
    public String action() {
        return "track|" + id;
    }
}
