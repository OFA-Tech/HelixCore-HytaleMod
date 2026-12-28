package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.util.Collection;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.ports.BondStore;

/** Keeps the bonds between players in one JSON file in the mod's data folder. */
public final class JsonBondStore implements BondStore {

    private static final Gson GSON = SavedJson.GSON;

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;

    public JsonBondStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
        saving = new Saving(errors);
    }

    @Override
    public Collection<Bond> load() {
        return JsonEntries.read(
                save,
                file,
                "bond",
                entry -> {
                    Bond bond = GSON.fromJson(entry, Bond.class);
                    Guard.notNull(bond.kind(), "kind");
                    Guard.notNull(bond.first(), "first");
                    Guard.notNull(bond.second(), "second");
                    return bond;
                },
                errors);
    }

    @Override
    public synchronized boolean save(Collection<Bond> bonds) {
        return saving.write(save, () -> GSON.toJson(bonds), "the bonds", file);
    }
}
