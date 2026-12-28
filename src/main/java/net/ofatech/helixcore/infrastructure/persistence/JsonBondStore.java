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
    private boolean failing;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;

    public JsonBondStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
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
        // Reported once per outage: a failed write is tried again every few seconds.
        boolean done =
                SavedJson.write(save, GSON.toJson(bonds), "the bonds", file, failing ? (message, cause) -> {} : errors);
        failing = !done;
        return done;
    }
}
