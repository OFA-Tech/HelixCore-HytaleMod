package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.helixcore.domain.ports.LostStore;

/** {@code tribes-lost.json}. If it is there and cannot be read, it is never written. */
public final class JsonLostStore implements LostStore {

    public static final SaveFormat FORMAT = SaveFormat.version(1);

    private static final Gson GSON = SavedJson.GSON;

    private record Lost(Map<String, Long> races) {}

    private final Save save;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;
    private boolean broken;

    public JsonLostStore(Save save, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.errors = errors;
        saving = new Saving(errors);
    }

    @Override
    public synchronized Optional<Map<String, Long>> load() {
        try {
            Optional<String> json = save.read();
            if (json.isPresent()) {
                return Optional.of(GSON.fromJson(json.get(), Lost.class).races());
            }
            // Nothing is also what a file we must not use reads as.
            broken = save.state() != Save.State.EMPTY;
        } catch (RuntimeException e) {
            errors.accept("Could not read the lost tribes; no race's tribe is founded again", e);
            broken = true;
        }
        return broken ? Optional.empty() : Optional.of(Map.of());
    }

    @Override
    public synchronized boolean save(Map<String, Long> lost) {
        return !broken && saving.write(save, () -> GSON.toJson(new Lost(lost)), "the lost tribes", null);
    }
}
