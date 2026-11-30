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
import java.util.function.BiConsumer;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.ports.BondStore;

/** Keeps the bonds between players in one JSON file in the mod's data folder. */
public final class JsonBondStore implements BondStore {

    private static final Gson GSON = new Gson();

    private final Path file;
    private final BiConsumer<String, Throwable> errors;

    public JsonBondStore(Path file, BiConsumer<String, Throwable> errors) {
        this.file = file;
        this.errors = errors;
    }

    @Override
    public Collection<Bond> load() {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            Bond[] bonds = GSON.fromJson(Files.readString(file), Bond[].class);
            return bonds == null
                    ? List.of()
                    : Arrays.stream(bonds)
                            .filter(bond -> bond != null
                                    && bond.kind() != null
                                    && bond.first() != null
                                    && bond.second() != null)
                            .toList();
        } catch (IOException | JsonParseException | NullPointerException | IllegalArgumentException e) {
            // Keep what could not be read, so the next save does not destroy it.
            try {
                Files.copy(
                        file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException copyFailed) {
                e.addSuppressed(copyFailed);
            }
            errors.accept("Could not read the bonds in " + file + "; starting with none", e);
            return List.of();
        }
    }

    @Override
    public synchronized void save(Collection<Bond> bonds) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, GSON.toJson(bonds));
        } catch (IOException | RuntimeException e) {
            errors.accept("Could not write the bonds to " + file, e);
        }
    }
}
