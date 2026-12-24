package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.function.BiConsumer;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.ports.GroupStore;

/** Keeps the groups in one JSON file in the mod's data folder. */
public final class JsonGroupStore implements GroupStore {

    private static final Gson GSON = new Gson();

    private final Path file;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param file where the groups are kept
     * @param errors receives a file that could not be read or written
     */
    public JsonGroupStore(Path file, BiConsumer<String, Throwable> errors) {
        this.file = file;
        this.errors = errors;
    }

    @Override
    public Collection<Group> load() {
        return JsonEntries.read(
                file,
                "group",
                entry -> {
                    Group group = GSON.fromJson(entry, Group.class);
                    if (!entry.getAsJsonObject().has("mains")) {
                        keepOld();
                    }
                    return group;
                },
                errors);
    }
    // Keeps the save from before main groups, once, for going back to an older version.
    private void keepOld() {
        Path backup = file.resolveSibling(file.getFileName() + ".before-main-groups");
        if (Files.exists(backup)) {
            return;
        }
        try {
            Files.copy(file, backup);
        } catch (IOException e) {
            errors.accept("Could not back up the groups to " + backup, e);
        }
    }

    @Override
    public synchronized void save(Collection<Group> groups) {
        try {
            SafeFile.write(file, GSON.toJson(groups));
        } catch (IOException | RuntimeException e) {
            errors.accept("Could not save the groups to " + file, e);
        }
    }
}
