package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.ofatech.helixcore.application.kind.KindsService.Type;
import net.ofatech.helixcore.domain.model.kind.Values;

/** Reads what a pack writes for the kinds of addons. */
final class PackKinds {

    /** One use of a kind in an entry of a pack. */
    record Use(Type type, String kind, Values values) {}

    private PackKinds() {}

    /** Whether a name is an addon's: HelixCore's own never have a colon. */
    static boolean addon(String name) {
        return name.indexOf(':') >= 0;
    }

    /**
     * @param without the fields HelixCore itself reads
     */
    static Values values(JsonObject o, String... without) {
        Set<String> own = Set.of(without);
        Map<String, Object> fields = new TreeMap<>();
        o.entrySet().forEach(field -> {
            if (!own.contains(field.getKey())) {
                fields.put(field.getKey(), plain(field.getValue()));
            }
        });
        return new Values(fields);
    }

    private static Object plain(JsonElement element) {
        return switch (element) {
            case JsonObject inside -> values(inside);
            case JsonArray list -> {
                List<Object> all = new ArrayList<>();
                list.forEach(one -> all.add(plain(one)));
                yield all;
            }
            case JsonPrimitive one when one.isBoolean() -> one.getAsBoolean();
            case JsonPrimitive one when one.isNumber() -> one.getAsDouble();
            case JsonPrimitive one -> one.getAsString();
            default -> null; // Values says which field is empty.
        };
    }

    /** Every use of an addon's kind in an entry that was read without a problem. */
    static List<Use> in(JsonObject entry) {
        List<Use> uses = new ArrayList<>();
        find(entry, uses);
        return uses;
    }

    private static void find(JsonObject o, List<Use> uses) {
        if (text(o.get("do")) && addon(o.get("do").getAsString())) {
            uses.add(new Use(Type.ACTION, o.get("do").getAsString(), values(o, "do")));
            // What is inside belongs to the addon.
            return;
        }
        o.entrySet().forEach(field -> {
            switch (field.getKey()) {
                case "when", "keepOnLogout" -> conditions(field.getValue(), uses);
                case "needs" -> kinds(field.getValue(), Type.REQUIREMENT, uses, "kind", "label");
                case "gives" -> kinds(field.getValue(), Type.CONTRIBUTION, uses, "kind");
                default -> inside(field.getValue(), uses);
            }
        });
    }

    private static void inside(JsonElement value, List<Use> uses) {
        if (value instanceof JsonObject object) {
            find(object, uses);
        } else if (value instanceof JsonArray list) {
            list.forEach(one -> inside(one, uses));
        }
    }

    private static void kinds(JsonElement value, Type type, List<Use> uses, String... own) {
        if (value instanceof JsonArray list) {
            list.forEach(one -> {
                if (one instanceof JsonObject o && text(o.get("kind"))) {
                    uses.add(new Use(type, o.get("kind").getAsString(), values(o, own)));
                } else {
                    inside(one, uses);
                }
            });
        }
    }

    private static void conditions(JsonElement when, List<Use> uses) {
        if (when instanceof JsonArray list) {
            list.forEach(one -> conditions(one, uses));
        } else if (when instanceof JsonObject o && text(o.get("is"))) {
            uses.add(new Use(Type.CONDITION, o.get("is").getAsString(), values(o, "is")));
        } else if (text(when)) {
            String said = when.getAsString();
            while (said.startsWith("not:")) {
                said = said.substring(4);
            }
            if (said.startsWith("is:")) {
                uses.add(new Use(Type.CONDITION, said.substring(3).trim(), Values.NONE));
            }
        }
    }

    private static boolean text(JsonElement element) {
        return element instanceof JsonPrimitive one && one.isString();
    }
}
