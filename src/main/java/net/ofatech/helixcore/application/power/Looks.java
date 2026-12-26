package net.ofatech.helixcore.application.power;

import java.util.LinkedHashMap;
import java.util.Map;

/** What a player's looks ask for, apart from the game's skin and model. */
public final class Looks {

    public static final String SCALE = "scale";
    public static final String MODEL = "model";

    private Looks() {}

    /** Whether the body can be left alone: a player who never had a look is not touched. */
    public static boolean nothing(Map<String, String> looks, boolean changedBefore) {
        return looks.isEmpty() && !changedBefore;
    }

    public static float scale(Map<String, String> looks) {
        return Float.parseFloat(looks.getOrDefault(SCALE, "1"));
    }

    /** The looks that are parts of the skin. */
    public static Map<String, String> parts(Map<String, String> looks) {
        Map<String, String> parts = new LinkedHashMap<>(looks);
        parts.remove(SCALE);
        parts.remove(MODEL);
        return parts;
    }
}
