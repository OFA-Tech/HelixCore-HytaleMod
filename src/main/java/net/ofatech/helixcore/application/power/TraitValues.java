package net.ofatech.helixcore.application.power;

import java.util.Map;

/** What the values of the stat and movement traits mean for a holder, apart from the game. */
public final class TraitValues {

    public static final String FLIGHT = "helixcore:flight";
    public static final String MOVE_SPEED = "helixcore:move-speed";

    private TraitValues() {}

    public static boolean flies(Map<String, Double> values) {
        return values.getOrDefault(FLIGHT, 0.0) > 0;
    }

    /** The speed for a base speed: the trait is a factor, and without it the speed is the base. */
    public static float speed(float base, Map<String, Double> values) {
        return (float) (base * values.getOrDefault(MOVE_SPEED, 1.0));
    }

    /** A bonus of nothing takes the modifier off; any other is added to the maximum. */
    public static boolean modifies(double bonus) {
        return bonus != 0;
    }
}
