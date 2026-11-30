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
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.HomeStore;

/** Keeps the homes in one JSON file in the mod's data folder. */
public final class JsonHomeStore implements HomeStore {

    private static final Gson GSON = new Gson();

    private final Path file;
    private final BiConsumer<String, Throwable> errors;

    public JsonHomeStore(Path file, BiConsumer<String, Throwable> errors) {
        this.file = file;
        this.errors = errors;
    }

    @Override
    public Collection<Home> load() {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            Home[] homes = GSON.fromJson(Files.readString(file), Home[].class);
            return homes == null
                    ? List.of()
                    : Arrays.stream(homes)
                            .filter(home -> home != null && home.owner() != null && home.world() != null)
                            .toList();
        } catch (IOException | JsonParseException | NullPointerException | IllegalArgumentException e) {
            // Keep what could not be read, so the next save does not destroy it.
            try {
                Files.copy(
                        file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException copyFailed) {
                e.addSuppressed(copyFailed);
            }
            errors.accept("Could not read the homes in " + file + "; starting with none", e);
            return List.of();
        }
    }

    @Override
    public synchronized void save(Collection<Home> homes) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(
                    file, GSON.toJson(homes.stream().filter(Objects::nonNull).toList()));
        } catch (IOException | RuntimeException e) {
            errors.accept("Could not write the homes to " + file, e);
        }
    }
}
