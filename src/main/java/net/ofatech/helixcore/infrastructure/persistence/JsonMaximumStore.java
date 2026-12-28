package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.util.Collection;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.ports.MaximumStore;

/** Keeps what admins set attributes to give at their maximum in one JSON file in the mod's data folder. */
public final class JsonMaximumStore implements MaximumStore {

    private static final Gson GSON = SavedJson.GSON;

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;

    public JsonMaximumStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
        saving = new Saving(errors);
    }

    @Override
    public Collection<Leveling.Maximum> load() {
        return JsonEntries.read(
                save,
                file,
                "attribute value",
                entry -> {
                    Leveling.Maximum one = GSON.fromJson(entry, Leveling.Maximum.class);
                    Guard.notNull(one.attributeId(), "attributeId");
                    Guard.notNull(one.traitId(), "traitId");
                    return one;
                },
                errors);
    }

    @Override
    public synchronized boolean save(Collection<Leveling.Maximum> maximums) {
        return saving.write(save, () -> GSON.toJson(maximums), "the attribute values", file);
    }
}
