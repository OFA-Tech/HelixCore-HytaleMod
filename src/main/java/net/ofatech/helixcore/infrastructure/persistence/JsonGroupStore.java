package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.util.Collection;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.ports.GroupStore;

/** Keeps the groups in one JSON file in the mod's data folder. */
public final class JsonGroupStore implements GroupStore {

    private static final Gson GSON = new Gson();

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;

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
    public Collection<Group> load() {
        return JsonEntries.read(save, file, "group", entry -> GSON.fromJson(entry, Group.class), errors);
    }

    @Override
    public synchronized void save(Collection<Group> groups) {
        SavedJson.write(save, GSON.toJson(groups), "the groups", file, errors);
    }
}
