package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.guard.Guard;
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
        return JsonEntries.read(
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
    public synchronized void save(Collection<Bond> bonds) {
        try {
            SafeFile.write(file, GSON.toJson(bonds));
        } catch (IOException | RuntimeException e) {
            errors.accept("Could not write the bonds to " + file, e);
        }
    }
}
