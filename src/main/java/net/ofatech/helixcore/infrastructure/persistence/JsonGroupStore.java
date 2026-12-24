package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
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
        if (!Files.exists(file)) {
            return List.of();
        }
        JsonArray saved;
        try {
            saved = GSON.fromJson(Files.readString(file), JsonArray.class);
        } catch (IOException | RuntimeException e) {
            keepBroken(e);
            errors.accept("Could not read the groups in " + file + "; starting with none", e);
            return List.of();
        }
        if (saved == null) {
            return List.of();
        }
        List<Group> groups = new ArrayList<>();
        boolean old = false;
        for (int index = 0; index < saved.size(); index++) {
            JsonElement entry = saved.get(index);
            try {
                Group group = GSON.fromJson(entry, Group.class);
                if (group != null) {
                    groups.add(group);
                    old |= !entry.getAsJsonObject().has("mains");
                }
            } catch (RuntimeException e) {
                keepBroken(e);
                errors.accept("Could not read the group " + nameOf(entry, index) + " in " + file, e);
            }
        }
        if (old) {
            keepOld();
        }
        return groups;
    }

    private static String nameOf(JsonElement entry, int index) {
        return entry.isJsonObject() && entry.getAsJsonObject().has("name")
                ? entry.getAsJsonObject().get("name").toString()
                : "number " + (index + 1);
    }

    // Keeps what could not be read, so the next save does not destroy it.
    private void keepBroken(Exception problem) {
        try {
            Files.copy(file, beside(".broken"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException copyFailed) {
            problem.addSuppressed(copyFailed);
        }
    }

    // Keeps the save from before main groups, once, for going back to an older version.
    private void keepOld() {
        Path backup = beside(".before-main-groups");
        if (Files.exists(backup)) {
            return;
        }
        try {
            Files.copy(file, backup);
        } catch (IOException e) {
            errors.accept("Could not back up the groups to " + backup, e);
        }
    }

    private Path beside(String ending) {
        return file.resolveSibling(file.getFileName() + ending);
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
