package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Objects;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.HomeStore;

/** Keeps the homes in one JSON file in the mod's data folder. */
public final class JsonHomeStore implements HomeStore {

    private static final Gson GSON = SavedJson.GSON;

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;

    public JsonHomeStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
        saving = new Saving(errors);
    }

    @Override
    public Collection<Home> load() {
        return JsonEntries.read(
                save,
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
        saving.write(
                save, () -> GSON.toJson(homes.stream().filter(Objects::nonNull).toList()), "the homes", file);
    }
}
