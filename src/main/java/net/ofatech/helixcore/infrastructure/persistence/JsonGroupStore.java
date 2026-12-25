package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.group.Faction;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.model.group.Waiting;
import net.ofatech.helixcore.domain.ports.GroupStore;

/** Keeps the groups and their relationships in one JSON file in the mod's data folder. */
public final class JsonGroupStore implements GroupStore {

    /**
     * Version 0 was a plain list of groups that each named their allies; factions came with version 2 and secret
     * memberships with version 3.
     */
    public static final SaveFormat FORMAT = SaveFormat.version(3)
            .upgrade(0, GroupUpgrades::relations)
            .upgrade(1, old -> old)
            .upgrade(2, old -> old);

    private static final Gson GSON = new Gson();

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    /** Entries that could not be read. They are written back, so someone can still repair them. */
    private final List<JsonElement> damagedGroups = new ArrayList<>();

    /** The same for relationships, with those that name a damaged group: they count again once it is repaired. */
    private final List<JsonElement> keptRelations = new ArrayList<>();

    private final List<JsonElement> keptFactions = new ArrayList<>();
    /** The groups named by a faction that was set aside. */
    private final Set<String> heldBack = new HashSet<>();

    /** Whether any group may be missing, because the save or an entry's id could not be read. */
    private boolean anyUnread;

    private boolean failureTold;
    private volatile boolean kept = true;

    /**
     * @param save the saved groups
     * @param file where they are kept
     * @param errors receives a file that could not be read or written
     */
    public JsonGroupStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
    }

    @Override
    public synchronized SavedGroups load() {
        damagedGroups.clear();
        keptRelations.clear();
        keptFactions.clear();
        heldBack.clear();
        // Empty also when ControlCore protects the save or moved it aside; it reports that itself.
        Optional<String> json = save.read();
        kept = switch (save.state()) {
            case NEWER, UPGRADE_FAILED, UNREADABLE -> false;
            default -> true;
        };
        anyUnread = !kept || save.state() == Save.State.DAMAGED;
        if (json.isEmpty()) {
            return SavedGroups.EMPTY;
        }
        JsonArray groups;
        JsonArray relations;
        JsonObject waiting;
        JsonArray factions;
        try {
            JsonObject saved = GSON.fromJson(json.get(), JsonObject.class);
            if (!saved.has("groups")) {
                throw new JsonParseException("It has no list of groups");
            }
            groups = saved.getAsJsonArray("groups");
            JsonElement listed = saved.get("relations");
            relations = listed == null || listed.isJsonNull() ? new JsonArray() : listed.getAsJsonArray();
            JsonElement waits = saved.get("waiting");
            waiting = waits == null || waits.isJsonNull() ? new JsonObject() : waits.getAsJsonObject();
            JsonElement joined = saved.get("factions");
            factions = joined == null || joined.isJsonNull() ? new JsonArray() : joined.getAsJsonArray();
        } catch (RuntimeException e) {
            SafeFile.keepBroken(file, e);
            errors.accept("Could not read the groups in " + file + "; starting with none", e);
            anyUnread = true;
            return SavedGroups.EMPTY;
        }
        List<Group> read = JsonEntries.each(
                groups,
                file,
                "group",
                entry -> GSON.fromJson(entry, Group.class),
                errors,
                (entry, cause) -> damagedGroups.add(entry));
        List<Relation> between = new ArrayList<>(JsonEntries.each(
                relations,
                file,
                "relationship",
                entry -> GSON.fromJson(entry, Relation.class),
                errors,
                (entry, cause) -> keptRelations.add(entry)));
        Set<String> damaged = damagedIds();
        read.forEach(group -> damaged.remove(group.id()));
        List<Faction> joined = new ArrayList<>(JsonEntries.each(
                factions,
                file,
                "faction",
                entry -> GSON.fromJson(entry, Faction.class),
                errors,
                (entry, cause) -> keptFactions.add(entry)));
        Set<String> groupIds = read.stream().map(Group::id).collect(Collectors.toSet());
        // A faction with a group that cannot be read waits whole, or it would end over a mistake in the file.
        joined.removeIf(faction -> {
            boolean waits = faction.joined().keySet().stream().anyMatch(id -> !groupIds.contains(id) && unread(id));
            if (waits) {
                keptFactions.add(GSON.toJsonTree(faction));
            }
            return waits;
        });
        for (JsonElement entry : keptFactions) {
            if (entry instanceof JsonObject faction) {
                if (faction.get("joined") instanceof JsonObject members) {
                    heldBack.addAll(members.keySet());
                }
                if (faction.get("id") instanceof JsonPrimitive id) {
                    damaged.add(id.getAsString());
                }
            }
        }
        Set<String> sides = new HashSet<>(groupIds);
        joined.forEach(faction -> sides.add(faction.id()));
        between.removeIf(relation -> {
            // A side that was not loaded may be a damaged group without a readable id.
            boolean waits = Stream.of(relation.first(), relation.second())
                    .anyMatch(side -> damaged.contains(side) || !sides.contains(side) && unread(side));
            if (waits) {
                keptRelations.add(GSON.toJsonTree(relation));
            }
            return waits;
        });
        return new SavedGroups(read, between, waiting(waiting), joined);
    }

    // One that cannot be read is left out: that player gets a main group at once.
    private Map<UUID, Waiting> waiting(JsonObject entries) {
        Map<UUID, Waiting> waiting = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : entries.entrySet()) {
            try {
                waiting.put(UUID.fromString(entry.getKey()), GSON.fromJson(entry.getValue(), Waiting.class));
            } catch (RuntimeException e) {
                errors.accept("Could not read who waits for a main group in " + file + ": " + entry.getKey(), e);
            }
        }
        return waiting;
    }

    private Set<String> damagedIds() {
        return damagedGroups.stream()
                .filter(JsonElement::isJsonObject)
                .map(entry -> entry.getAsJsonObject().get("id"))
                .filter(id -> id != null && id.isJsonPrimitive())
                .map(JsonElement::getAsString)
                .collect(Collectors.toSet());
    }

    @Override
    public synchronized void save(SavedGroups groups) {
        JsonObject all = new JsonObject();
        all.add("groups", list(groups.groups(), damagedGroups));
        all.add("relations", list(groups.relations(), keptRelations));
        all.add("waiting", GSON.toJsonTree(groups.waiting()));
        all.add("factions", list(groups.factions(), keptFactions));
        Result<Void> written = save.write(GSON.toJson(all));
        kept = written.isSuccess();
        // Groups are saved at every change, so a save that keeps failing is reported once.
        if (!kept && !failureTold) {
            errors.accept(
                    "Could not save the groups to " + file,
                    new IllegalStateException(written.error().code()));
        }
        failureTold = !kept;
    }

    @Override
    public synchronized boolean unread(String groupId) {
        return anyUnread || damagedIds().contains(groupId) || damagedIds().size() < damagedGroups.size();
    }

    @Override
    public synchronized Set<String> heldRelations() {
        Set<String> ids = new HashSet<>();
        for (JsonElement entry : keptRelations) {
            try {
                Relation relation = GSON.fromJson(entry, Relation.class);
                ids.add(relation.id());
            } catch (RuntimeException e) {
                // One that cannot be read at all has no id to wait for.
            }
        }
        return ids;
    }

    @Override
    public synchronized int damagedGroups() {
        return damagedGroups.size();
    }

    @Override
    public synchronized int heldFactions() {
        return keptFactions.size();
    }

    @Override
    public synchronized boolean nameless() {
        return anyUnread || damagedIds().size() < damagedGroups.size();
    }

    @Override
    public synchronized boolean heldBack(String groupId) {
        return heldBack.contains(groupId);
    }

    @Override
    public boolean kept() {
        return kept;
    }

    private static JsonArray list(List<?> entries, List<JsonElement> damaged) {
        JsonArray list = new JsonArray();
        entries.forEach(entry -> list.add(GSON.toJsonTree(entry)));
        damaged.forEach(list::add);
        return list;
    }
}
