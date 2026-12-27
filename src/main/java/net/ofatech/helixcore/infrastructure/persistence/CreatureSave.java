package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.individual.Individual.Lived;

/**
 * What HelixCore saves on a creature, as one text. It has its own version number, because ControlCore's saves are
 * files and this is inside the world.
 *
 * @param text what is saved; blank for nothing yet
 * @param level its level; 0 for none
 * @param memory what it remembers about players
 * @param readable whether the text could be read; one that could not is never replaced
 * @param areaLevel whether the level was rolled from an area's range
 */
public record CreatureSave(String text, int level, CreatureMemory memory, boolean readable, boolean areaLevel) {

    private static final int VERSION = 1;

    public Lived lived() {
        return new Lived(level, memory, areaLevel);
    }

    /**
     * @param text what is saved on the creature; blank for nothing yet
     * @param errors receives why the text could not be read
     * @return what it says; nothing when it is damaged or comes from a newer version
     */
    public static CreatureSave read(String text, BiConsumer<String, Throwable> errors) {
        if (text.isBlank()) {
            return new CreatureSave(text, 0, CreatureMemory.EMPTY, true, false);
        }
        try {
            JsonObject saved = JsonParser.parseString(text).getAsJsonObject();
            int version = saved.has("version") ? saved.get("version").getAsInt() : 0;
            int level = saved.has("level") ? saved.get("level").getAsInt() : 0;
            if (version < 0 || version > VERSION || level < 0) {
                throw new IllegalArgumentException("Version " + version + ", level " + level);
            }
            Map<UUID, CreatureMemory.Row> rows = new HashMap<>();
            if (saved.has("memory")) {
                saved.getAsJsonObject("memory").entrySet().forEach(entry -> {
                    JsonObject row = entry.getValue().getAsJsonObject();
                    rows.put(
                            UUID.fromString(entry.getKey()),
                            new CreatureMemory.Row(
                                    row.get("familiarity").getAsDouble(),
                                    row.get("regard").getAsDouble(),
                                    Instant.parse(row.get("last").getAsString())));
                });
            }
            boolean areaLevel = saved.has("areaLevel") && saved.get("areaLevel").getAsBoolean();
            return new CreatureSave(text, level, new CreatureMemory(rows), true, areaLevel);
        } catch (RuntimeException e) {
            errors.accept("Could not read what is saved on a creature; it is kept as it is: " + text, e);
            return new CreatureSave(text, 0, CreatureMemory.EMPTY, false, false);
        }
    }

    /**
     * @return this with another level and memory; unchanged when the text could not be read
     */
    public CreatureSave with(int newLevel, CreatureMemory newMemory) {
        return with(new Lived(newLevel, newMemory, areaLevel));
    }

    public CreatureSave with(Lived lived) {
        if (!readable) {
            return this;
        }
        JsonObject next = new JsonObject();
        next.addProperty("version", VERSION);
        next.addProperty("level", lived.level());
        if (lived.areaLevel()) {
            next.addProperty("areaLevel", true);
        }
        JsonObject rows = new JsonObject();
        new TreeMap<>(lived.memory().rows()).forEach((player, row) -> {
            JsonObject saved = new JsonObject();
            saved.addProperty("familiarity", row.familiarity());
            saved.addProperty("regard", row.regard());
            saved.addProperty("last", row.last().toString());
            rows.add(player.toString(), saved);
        });
        if (!rows.isEmpty()) {
            next.add("memory", rows);
        }
        return new CreatureSave(next.toString(), lived.level(), lived.memory(), true, lived.areaLevel());
    }
}
