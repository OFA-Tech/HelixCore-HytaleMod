package net.ofatech.helixcore.infrastructure.persistence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.helixcore.domain.ports.UniqueStore;

/** Keeps the holders of one-holder powers in a small text file: a power's id, a tab, its holder. */
public final class FileUniqueStore implements UniqueStore {

    private final Path file;
    private final BiConsumer<String, Throwable> errors;

    public FileUniqueStore(Path file, BiConsumer<String, Throwable> errors) {
        this.file = file;
        this.errors = errors;
    }

    @Override
    public Map<String, UUID> load() {
        Map<String, UUID> holders = new HashMap<>();
        if (!Files.exists(file)) {
            return holders;
        }
        try {
            for (String line : Files.readAllLines(file)) {
                String[] part = line.split("\t");
                if (part.length == 2) {
                    try {
                        holders.put(part[0], UUID.fromString(part[1]));
                    } catch (IllegalArgumentException e) {
                        SafeFile.keepBroken(file, e);
                        errors.accept("Skipped a line of " + file + " that names no player: " + line, e);
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            SafeFile.keepBroken(file, e);
            errors.accept("Could not read who holds what in " + file, e);
        }
        return holders;
    }

    @Override
    public synchronized void save(Map<String, UUID> holders) {
        List<String> lines = new ArrayList<>();
        holders.forEach((unique, holder) -> lines.add(unique + "\t" + holder));
        try {
            SafeFile.write(file, String.join("\n", lines));
        } catch (IOException | RuntimeException e) {
            errors.accept("Could not write who holds what to " + file, e);
        }
    }
}
