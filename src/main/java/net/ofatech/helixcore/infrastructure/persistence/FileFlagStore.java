package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.helixcore.domain.ports.FlagStore;

/** Keeps the server's flags in one file in the mod's data folder. */
public final class FileFlagStore implements FlagStore {

    private static final Gson GSON = SavedJson.GSON;

    /** Version 0 was a text file with one flag a line. */
    public static final SaveFormat FORMAT = SaveFormat.version(1)
            .upgrade(
                    0,
                    text -> GSON.toJson(text.lines()
                            .map(String::trim)
                            .filter(line -> !line.isEmpty())
                            .toList()));

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;

    public FileFlagStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
        saving = new Saving(errors);
    }

    @Override
    public Set<String> load() {
        SavedJson.dropEmpty(file, errors);
        return new TreeSet<>(JsonEntries.read(save, file, "flag", entry -> entry.getAsString(), errors));
    }

    @Override
    public void save(Set<String> flags) {
        saving.write(save, () -> GSON.toJson(new TreeSet<>(flags)), "the server's flags", file);
    }
}
