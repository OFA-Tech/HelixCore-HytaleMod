package net.ofatech.helixcore.infrastructure.persistence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import net.ofatech.helixcore.domain.ports.FlagStore;

/** Keeps the server's flags in a text file, one a line. */
public final class FileFlagStore implements FlagStore {

    private final Path file;
    private final BiConsumer<String, Throwable> errors;

    public FileFlagStore(Path file, BiConsumer<String, Throwable> errors) {
        this.file = file;
        this.errors = errors;
    }

    @Override
    public Set<String> load() {
        Set<String> flags = new TreeSet<>();
        if (Files.exists(file)) {
            try {
                for (String line : Files.readAllLines(file)) {
                    if (!line.isBlank()) {
                        flags.add(line.trim());
                    }
                }
            } catch (IOException | RuntimeException e) {
                errors.accept("Could not read the server's flags in " + file, e);
            }
        }
        return flags;
    }

    @Override
    public synchronized void save(Set<String> flags) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.write(file, new TreeSet<>(flags));
        } catch (IOException | RuntimeException e) {
            errors.accept("Could not write the server's flags to " + file, e);
        }
    }
}
