package net.ofatech.helixcore.application.world;

/** What the facts conditions ask about are worked out from. */
public final class FactRules {

    private static final double DAYLIGHT = 0.2;
    private static final int LIT = 10;

    private FactRules() {}

    /** @param sunlight the game's sunlight factor, 0 to 1 */
    public static boolean night(double sunlight) {
        return sunlight < DAYLIGHT;
    }

    public static boolean inSunlight(double sunlight, int skyLight) {
        return !night(sunlight) && (int) (skyLight * sunlight) >= LIT;
    }

    public static long day(long seconds, long secondsAtStart, long secondsPerDay) {
        return Math.floorDiv(seconds - secondsAtStart, secondsPerDay);
    }

    /** The game counts reputation in whole numbers; 0 moves nothing. */
    public static int reputation(double by) {
        return (int) Math.round(by);
    }
}
