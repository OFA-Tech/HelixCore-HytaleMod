package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.ofatech.helixcore.domain.model.group.Relation;

/** The steps that bring an older {@code groups.json} up to date. */
final class GroupUpgrades {

    private static final Gson GSON = SavedJson.GSON;

    private GroupUpgrades() {}

    /**
     * Turns the allies each group named into one record per pair. An alliance only one side knows never protected
     * anyone, so it is dropped. An entry that is no group stays as it is.
     */
    static String relations(String old) {
        JsonArray groups = JsonParser.parseString(old).getAsJsonArray();
        Map<String, Set<String>> allies = new TreeMap<>();
        for (JsonElement entry : groups) {
            if (entry instanceof JsonObject group
                    && group.remove("allies") instanceof JsonArray named
                    && group.has("id")
                    && group.get("id").isJsonPrimitive()) {
                Set<String> ids = new HashSet<>();
                named.forEach(id -> {
                    if (id.isJsonPrimitive()) {
                        ids.add(id.getAsString());
                    }
                });
                allies.put(group.get("id").getAsString(), ids);
            }
        }
        JsonArray relations = new JsonArray();
        allies.forEach((group, named) -> named.stream()
                .filter(other -> group.compareTo(other) < 0
                        && allies.getOrDefault(other, Set.of()).contains(group))
                .sorted()
                .forEach(other -> relations.add(GSON.toJsonTree(new Relation(group, other, Relation.Kind.ALLY, 0)))));
        JsonObject all = new JsonObject();
        all.add("groups", groups);
        all.add("relations", relations);
        return all.toString();
    }
}
