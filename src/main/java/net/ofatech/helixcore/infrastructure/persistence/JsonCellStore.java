package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.helixcore.domain.model.tribe.Cells;
import net.ofatech.helixcore.domain.ports.CellStore;

/** {@code tribes/decided.json}. If it is there and cannot be read, it is never written and no camp is founded. */
public final class JsonCellStore implements CellStore {

    public static final SaveFormat FORMAT = SaveFormat.version(1);

    private static final Gson GSON = SavedJson.GSON;

    private final Save save;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;
    private boolean broken;

    public JsonCellStore(Save save, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.errors = errors;
        saving = new Saving(errors);
    }

    @Override
    public synchronized Optional<Cells> load() {
        try {
            Optional<String> json = save.read();
            if (json.isPresent()) {
                return Optional.of(GSON.fromJson(json.get(), Cells.class));
            }
            // Nothing is also what a file we must not use reads as.
            broken = save.state() != Save.State.EMPTY;
        } catch (RuntimeException e) {
            errors.accept("Could not read the camp cells; no camp is founded", e);
            broken = true;
        }
        return broken ? Optional.empty() : Optional.of(Cells.NONE);
    }

    @Override
    public synchronized boolean save(Cells cells) {
        if (broken) {
            return false;
        }
        return saving.write(save, () -> GSON.toJson(cells), "the camp cells", null);
    }
}
