package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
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
        try {
            Group[] groups = GSON.fromJson(Files.readString(file), Group[].class);
            return groups == null
                    ? List.of()
                    : Arrays.stream(groups).filter(Objects::nonNull).toList();
        } catch (IOException | JsonParseException | NullPointerException | IllegalArgumentException e) {
            // Keep what could not be read, so the next save does not destroy it.
            try {
                Files.copy(
                        file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException copyFailed) {
                e.addSuppressed(copyFailed);
            }
            errors.accept("Could not read the groups in " + file + "; starting with none", e);
            return List.of();
        }
    }

    @Override
    public synchronized void save(Collection<Group> groups) {
        try {
            Files.createDirectories(file.getParent());
            // Written beside the file and moved over it, so a crash mid-write cannot leave half a file.
            Path next = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(next, GSON.toJson(groups));
            Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            errors.accept("Could not save the groups to " + file, e);
        }
    }
}
