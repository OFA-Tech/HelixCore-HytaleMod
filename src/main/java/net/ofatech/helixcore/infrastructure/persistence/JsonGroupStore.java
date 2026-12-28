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
     * memberships with version 3. Version 4 remembers the last leader of each group that ends.
     */
    public static final SaveFormat FORMAT = SaveFormat.version(4)
            .upgrade(0, GroupUpgrades::relations)
            .upgrade(1, old -> old)
            .upgrade(2, old -> old)
            .upgrade(3, old -> old);

    private static final Gson GSON = SavedJson.GSON;

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    /** Entries that could not be read. They are written back, so someone can still repair them. */
    private final List<JsonElement> damagedGroups = new ArrayList<>();

    /** The same for relationships, with those that name a damaged group: they count again once it is repaired. */
    private final List<JsonElement> keptRelations = new ArrayList<>();

    private final List<JsonElement> keptFactions = new ArrayList<>();
    private final List<JsonElement> keptEndedLeaders = new ArrayList<>();
    /** The groups named by a faction that was set aside. */
    private final Set<String> heldBack = new HashSet<>();

    /** Whether any group may be missing, because the save or an entry's id could not be read. */
    private volatile boolean anyUnread;

    private volatile boolean writable = true;
    // The relationships or the factions are no list, so there may be wars in there.
    private boolean partUnread;

    /** Waits that cannot be read, by the key they had; a player's goes once they are released. */
    private final Map<String, JsonElement> keptWaiting = new HashMap<>();

    // Worked out by load and read without the lock, which is held while the file is written.
    private volatile Held held = new Held(Set.of(), Set.of(), Map.of(), Set.of(), 0, 0, 0, false, false);
    // Whether the file could be neither read nor copied, so that writing over it would lose it.
    private boolean uncopied;
    private volatile String setAside = "";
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
        keptWaiting.clear();
        uncopied = false;
        setAside = "";
        keptRelations.clear();
        keptFactions.clear();
        keptEndedLeaders.clear();
        heldBack.clear();
        partUnread = false;
        // Empty also when ControlCore protects the save or moved it aside; it reports that itself.
        Optional<String> json = save.read();
        kept = switch (save.state()) {
            case NEWER, UPGRADE_FAILED, UNREADABLE -> false;
            default -> true;
        };
        anyUnread = !kept || save.state() == Save.State.DAMAGED;
        writable = kept;
        if (save.state() == Save.State.DAMAGED) {
            // ControlCore names the copy it made itself; a mod is not told it.
            setAside = file.getFileName()
                    + " could not be read; ControlCore moved it aside and lists the copy with its damaged saves.";
        }
        if (json.isEmpty()) {
            publish();
            return SavedGroups.EMPTY;
        }
        JsonArray groups;
        JsonArray relations;
        JsonObject waiting;
        JsonArray factions;
        JsonArray endedLeaders;
        try {
            JsonObject saved = GSON.fromJson(json.get(), JsonObject.class);
            if (!saved.has("groups")) {
                throw new JsonParseException("It has no list of groups");
            }
            groups = saved.getAsJsonArray("groups");
            relations = listed(saved, "relations", keptRelations);
            JsonElement waits = saved.get("waiting");
            if (waits != null && !waits.isJsonNull() && !waits.isJsonObject()) {
                // Under a key that names no player, so it is counted and written back.
                keptWaiting.put("unreadable", waits);
                wrongShape("waiting");
            }
            waiting = waits != null && waits.isJsonObject() ? waits.getAsJsonObject() : new JsonObject();
            factions = listed(saved, "factions", keptFactions);
            JsonElement ended = saved.get("endedLeaders");
            if (ended != null && !ended.isJsonNull() && !ended.isJsonArray()) {
                keptEndedLeaders.add(ended);
                wrongShape("endedLeaders");
            }
            endedLeaders = ended != null && ended.isJsonArray() ? ended.getAsJsonArray() : new JsonArray();
        } catch (RuntimeException e) {
            Optional<Path> copy = SafeFile.keepBroken(file, e);
            uncopied = copy.isEmpty();
            setAside = SafeFile.said(file, copy);
            kept &= !uncopied;
            writable = kept;
            errors.accept("Could not read the groups in " + file + "; starting with none", e);
            anyUnread = true;
            publish();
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
        // Also what an earlier save wrote back from a part of the wrong shape: no id can be read in there, so no
        // group is taken to be free of a war or a faction.
        if (!keptRelations.stream().allMatch(JsonGroupStore::toldRelation)
                || !keptFactions.stream().allMatch(JsonGroupStore::toldFaction)) {
            anyUnread = true;
            partUnread = true;
        }
        Set<String> groupIds = read.stream().map(Group::id).collect(Collectors.toSet());
        // A faction with a group that cannot be read waits whole, or it would end over a mistake in the file.
        joined.removeIf(faction -> {
            boolean waits = faction.joined().keySet().stream().anyMatch(id -> !groupIds.contains(id) && missing(id));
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
                    .anyMatch(side -> damaged.contains(side) || !sides.contains(side) && missing(side));
            if (waits) {
                keptRelations.add(GSON.toJsonTree(relation));
            }
            return waits;
        });
        Map<UUID, Waiting> waits = waiting(waiting);
        publish();
        return new SavedGroups(read, between, waits, joined, endedLeaders(endedLeaders));
    }

    private record EndedLeader(String group, UUID leader) {}

    private Map<String, UUID> endedLeaders(JsonArray entries) {
        Map<String, UUID> leaders = new HashMap<>();
        Set<String> disputed = new HashSet<>();
        for (EndedLeader entry : JsonEntries.each(
                entries,
                file,
                "ended group leader",
                element -> {
                    JsonObject ended = element.getAsJsonObject();
                    String group =
                            text(ended, "group").filter(id -> !id.isBlank()).orElseThrow();
                    UUID leader =
                            text(ended, "leader").flatMap(JsonGroupStore::uuid).orElseThrow();
                    return new EndedLeader(group, leader);
                },
                errors,
                (entry, cause) -> keptEndedLeaders.add(entry))) {
            UUID previous = leaders.putIfAbsent(entry.group(), entry.leader());
            if (previous != null && !previous.equals(entry.leader())) {
                disputed.add(entry.group());
                keptEndedLeaders.add(GSON.toJsonTree(entry));
            }
        }
        for (String group : disputed) {
            keptEndedLeaders.add(GSON.toJsonTree(new EndedLeader(group, leaders.remove(group))));
            errors.accept("Conflicting last leaders for " + group + " in " + file + "; kept for repair", null);
        }
        return leaders;
    }

    private static boolean toldRelation(JsonElement entry) {
        return entry instanceof JsonObject relation
                && text(relation, "kind")
                        .filter(kind -> Stream.of(Relation.Kind.values())
                                .anyMatch(known -> known.name().equals(kind)))
                        .isPresent();
    }

    private static boolean toldFaction(JsonElement entry) {
        return entry instanceof JsonObject faction
                && text(faction, "id").isPresent()
                && faction.get("joined") instanceof JsonObject;
    }

    // A part that is no list costs only itself: it is kept like a damaged entry of that list.
    private JsonArray listed(JsonObject saved, String part, List<JsonElement> kept) {
        JsonElement value = saved.get(part);
        if (value == null || value.isJsonNull()) {
            return new JsonArray();
        }
        if (value.isJsonArray()) {
            return value.getAsJsonArray();
        }
        kept.add(value);
        wrongShape(part);
        // No id can be read in there, so no group is taken to be free of a war or a faction.
        anyUnread = true;
        partUnread = true;
        setAside = (setAside + " In " + file.getFileName() + ", the " + part
                        + " could not be read; they are kept as they are.")
                .strip();
        return new JsonArray();
    }

    private void wrongShape(String part) {
        errors.accept(
                "Could not read the " + part + " in " + file + "; kept as they are",
                new JsonParseException("Wrong shape"));
    }

    // One that cannot be read is kept as it is.
    private Map<UUID, Waiting> waiting(JsonObject entries) {
        Map<UUID, Waiting> waiting = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : entries.entrySet()) {
            try {
                waiting.put(UUID.fromString(entry.getKey()), GSON.fromJson(entry.getValue(), Waiting.class));
            } catch (RuntimeException e) {
                // In the spelling a save uses, or the player would end up in the file twice.
                keptWaiting.put(uuid(entry.getKey()).map(UUID::toString).orElse(entry.getKey()), entry.getValue());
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
        if (uncopied) {
            return;
        }
        JsonObject all = new JsonObject();
        all.add("groups", list(groups.groups(), damagedGroups));
        all.add("relations", list(groups.relations(), keptRelations));
        // A player who is no longer waiting has been released.
        keptWaiting
                .keySet()
                .removeIf(key -> uuid(key)
                        .filter(player -> !groups.waiting().containsKey(player))
                        .isPresent());
        JsonObject waits = GSON.toJsonTree(groups.waiting()).getAsJsonObject();
        keptWaiting.forEach(waits::add);
        all.add("waiting", waits);
        all.add("factions", list(groups.factions(), keptFactions));
        all.add(
                "endedLeaders",
                list(
                        groups.endedLeaders().entrySet().stream()
                                .map(entry -> new EndedLeader(entry.getKey(), entry.getValue()))
                                .toList(),
                        keptEndedLeaders));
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

    // As unread(), for the load, which has not published yet.
    private boolean missing(String groupId) {
        Set<String> ids = damagedIds();
        return anyUnread || ids.contains(groupId) || ids.size() < damagedGroups.size();
    }

    private record Held(
            Set<String> ids,
            Set<String> back,
            Map<String, Set<String>> wars,
            Set<UUID> waiting,
            int namelessWaiting,
            int groups,
            int factions,
            boolean nameless,
            boolean warsUnread) {}

    // What the load left out, for the questions that must not wait for a write.
    private void publish() {
        Map<String, Set<String>> wars = new HashMap<>();
        Set<String> ids = damagedIds();
        boolean warsUnread = partUnread;
        for (JsonElement entry : keptRelations) {
            if (!(entry instanceof JsonObject relation)
                    || !text(relation, "kind").equals(Optional.of(Relation.Kind.WAR.name()))) {
                continue;
            }
            List<String> sides = Stream.of("first", "second")
                    .flatMap(key -> text(relation, key).stream())
                    .toList();
            warsUnread |= sides.size() < 2;
            // As Relation.id(), so who waited for it before the damage still does.
            String id = String.join("|", sides) + "|"
                    + (relation.get("since") instanceof JsonPrimitive since ? since.getAsString() : "");
            for (String side : sides) {
                wars.computeIfAbsent(side, key -> new HashSet<>()).add(id);
                for (String member : membersOfHeld(side)) {
                    wars.computeIfAbsent(member, key -> new HashSet<>()).add(id);
                }
            }
        }
        held = new Held(
                Set.copyOf(ids),
                Set.copyOf(heldBack),
                Map.copyOf(wars),
                keptWaiting.keySet().stream().flatMap(key -> uuid(key).stream()).collect(Collectors.toSet()),
                (int) keptWaiting.keySet().stream()
                        .filter(key -> uuid(key).isEmpty())
                        .count(),
                damagedGroups.size(),
                keptFactions.size(),
                ids.size() < damagedGroups.size(),
                warsUnread);
    }

    private static Optional<String> text(JsonObject entry, String key) {
        return entry.get(key) instanceof JsonPrimitive value && value.isString()
                ? Optional.of(value.getAsString())
                : Optional.empty();
    }

    // The groups of a faction that is held back.
    private Set<String> membersOfHeld(String factionId) {
        return keptFactions.stream()
                .filter(JsonElement::isJsonObject)
                .map(JsonElement::getAsJsonObject)
                .filter(faction -> faction.get("id") instanceof JsonPrimitive id
                        && id.getAsString().equals(factionId))
                .filter(faction -> faction.get("joined") instanceof JsonObject)
                .flatMap(faction -> faction.getAsJsonObject("joined").keySet().stream())
                .collect(Collectors.toSet());
    }

    private static Optional<UUID> uuid(String key) {
        try {
            return Optional.of(UUID.fromString(key));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    @Override
    public boolean unread(String groupId) {
        return anyUnread || held.ids().contains(groupId) || held.nameless();
    }

    @Override
    public boolean warsUnread() {
        return held.warsUnread();
    }

    @Override
    public Map<String, Set<String>> heldWars() {
        return held.wars();
    }

    @Override
    public Set<UUID> unreadWaiting() {
        return held.waiting();
    }

    @Override
    public int namelessWaiting() {
        return held.namelessWaiting();
    }

    @Override
    public String setAside() {
        return setAside;
    }

    @Override
    public int damagedGroups() {
        return held.groups();
    }

    @Override
    public int heldFactions() {
        return held.factions();
    }

    @Override
    public boolean nameless() {
        return anyUnread || held.nameless();
    }

    @Override
    public boolean heldBack(String groupId) {
        return held.back().contains(groupId);
    }

    @Override
    public boolean writable() {
        return writable;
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
