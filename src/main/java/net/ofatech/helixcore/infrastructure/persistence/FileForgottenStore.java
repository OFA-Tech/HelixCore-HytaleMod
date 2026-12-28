package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.ports.ForgottenStore;

/** Keeps whom creatures were told to forget in one file in the mod's data folder. */
public final class FileForgottenStore implements ForgottenStore {

    private record Forgotten(UUID player, String at) {}

    private static final Gson GSON = SavedJson.GSON;

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;

    public FileForgottenStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
        saving = new Saving(errors);
    }

    @Override
    public Map<UUID, Instant> load() {
        Map<UUID, Instant> forgotten = new HashMap<>();
        JsonEntries.read(
                        save,
                        file,
                        "forgotten player",
                        entry -> {
                            Forgotten one = GSON.fromJson(entry, Forgotten.class);
                            return Map.entry(
                                    Guard.notNull(one.player(), "player"),
                                    Instant.parse(Guard.notNull(one.at(), "at")));
                        },
                        errors)
                .forEach(one -> forgotten.put(one.getKey(), one.getValue()));
        return forgotten;
    }

    @Override
    public void save(Map<UUID, Instant> forgotten) {
        List<Forgotten> all = forgotten.entrySet().stream()
                .map(entry -> new Forgotten(entry.getKey(), entry.getValue().toString()))
                .toList();
        saving.write(save, () -> GSON.toJson(all), "whom creatures were told to forget", file);
    }
}
