package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.ports.GroupStore;

/** Keeps the groups and their relationships in one JSON file in the mod's data folder. */
public final class JsonGroupStore implements GroupStore {

    /** Version 0 was a plain list of groups that each named their allies. */
    public static final SaveFormat FORMAT = SaveFormat.version(1).upgrade(0, GroupUpgrades::relations);

    private static final Gson GSON = new Gson();

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    /** Entries that could not be read. They are written back, so someone can still repair them. */
    private final List<JsonElement> damagedGroups = new ArrayList<>();

    private final List<JsonElement> damagedRelations = new ArrayList<>();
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
        damagedRelations.clear();
        // Empty also when ControlCore protects the save or moved it aside; it reports that itself.
        Optional<String> json = save.read();
        kept = switch (save.state()) {
            case NEWER, UPGRADE_FAILED, UNREADABLE -> false;
            default -> true;
        };
        if (json.isEmpty()) {
            return SavedGroups.EMPTY;
        }
        JsonArray groups;
        JsonArray relations;
        try {
            JsonObject saved = GSON.fromJson(json.get(), JsonObject.class);
            groups = saved.getAsJsonArray("groups");
            relations = saved.getAsJsonArray("relations");
        } catch (RuntimeException e) {
            SafeFile.keepBroken(file, e);
            errors.accept("Could not read the groups in " + file + "; starting with none", e);
            return SavedGroups.EMPTY;
        }
        return new SavedGroups(
                JsonEntries.each(
                        groups,
                        file,
                        "group",
                        entry -> GSON.fromJson(entry, Group.class),
                        errors,
                        (entry, cause) -> damagedGroups.add(entry)),
                JsonEntries.each(
                        relations,
                        file,
                        "relationship",
                        entry -> GSON.fromJson(entry, Relation.class),
                        errors,
                        (entry, cause) -> damagedRelations.add(entry)));
    }

    @Override
    public synchronized void save(SavedGroups groups) {
        JsonObject all = new JsonObject();
        all.add("groups", list(groups.groups(), damagedGroups));
        all.add("relations", list(groups.relations(), damagedRelations));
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
