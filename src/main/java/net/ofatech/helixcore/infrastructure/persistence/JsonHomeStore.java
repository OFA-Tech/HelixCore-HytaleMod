package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Objects;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.HomeStore;

/** Keeps the homes in one JSON file in the mod's data folder. */
public final class JsonHomeStore implements HomeStore {

    private static final Gson GSON = new Gson();

    private final Path file;
    private final BiConsumer<String, Throwable> errors;

    public JsonHomeStore(Path file, BiConsumer<String, Throwable> errors) {
        this.file = file;
        this.errors = errors;
    }

    @Override
    public Collection<Home> load() {
        return JsonEntries.read(
                file,
                "home",
                entry -> {
                    Home home = GSON.fromJson(entry, Home.class);
                    Guard.notNull(home.owner(), "owner");
                    Guard.notNull(home.world(), "world");
                    return home;
                },
                errors);
    }

    @Override
    public synchronized void save(Collection<Home> homes) {
        try {
            SafeFile.write(
                    file, GSON.toJson(homes.stream().filter(Objects::nonNull).toList()));
        } catch (IOException | RuntimeException e) {
            errors.accept("Could not write the homes to " + file, e);
        }
    }
}
