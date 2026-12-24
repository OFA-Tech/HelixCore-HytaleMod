package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.util.HashSet;
import java.util.Set;

/** What an encounter's file names, to know the creatures that take part in it. */
public final class EncounterCast {

    private EncounterCast() {}

    /**
     * An encounter names a role in many ways: spawned, watched for, or as a parameter used elsewhere in the file.
     *
     * @param json the text of an encounter's file
     * @return every text value in it, roles among them
     */
    public static Set<String> named(String json) {
        Set<String> names = new HashSet<>();
        collect(JsonParser.parseString(json), names);
        return names;
    }

    private static void collect(JsonElement value, Set<String> names) {
        if (value.isJsonObject()) {
            value.getAsJsonObject().asMap().values().forEach(inner -> collect(inner, names));
        } else if (value.isJsonArray()) {
            value.getAsJsonArray().forEach(inner -> collect(inner, names));
        } else if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            names.add(value.getAsString());
        }
    }
}
