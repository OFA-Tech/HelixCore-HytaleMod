package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.function.BiConsumer;
import java.util.function.IntUnaryOperator;

/**
 * The text HelixCore saves on a creature. It has its own version number, because ControlCore's saves are files and
 * this is inside the world.
 */
public final class CreatureSave {

    private static final int VERSION = 1;

    private CreatureSave() {}

    /**
     * @param text what is saved on the creature; blank for nothing yet
     * @param level is given the saved level, 0 for none, and returns the one to save
     * @param errors receives why the text could not be read
     * @return what to save now: the same text when it could not be read or comes from a newer version
     */
    public static String update(String text, IntUnaryOperator level, BiConsumer<String, Throwable> errors) {
        int saved;
        try {
            saved = text.isBlank() ? 0 : read(JsonParser.parseString(text).getAsJsonObject());
        } catch (RuntimeException e) {
            errors.accept("Could not read what is saved on a creature; it is kept as it is: " + text, e);
            level.applyAsInt(0);
            return text;
        }
        JsonObject next = new JsonObject();
        next.addProperty("version", VERSION);
        next.addProperty("level", level.applyAsInt(saved));
        return next.toString();
    }

    private static int read(JsonObject saved) {
        int version = saved.has("version") ? saved.get("version").getAsInt() : 0;
        int level = saved.has("level") ? saved.get("level").getAsInt() : 0;
        if (version < 0 || version > VERSION || level < 0) {
            throw new IllegalArgumentException("Version " + version + ", level " + level);
        }
        return level;
    }
}
