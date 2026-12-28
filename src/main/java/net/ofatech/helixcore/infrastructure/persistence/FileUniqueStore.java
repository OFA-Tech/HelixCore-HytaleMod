package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.ports.UniqueStore;

/** Keeps the holders of one-holder powers in one file in the mod's data folder. */
public final class FileUniqueStore implements UniqueStore {

    private record Held(String name, UUID holder) {}

    /** Version 0 was a text file: a power's id, a tab, its holder. */
    public static final SaveFormat FORMAT = SaveFormat.version(1).upgrade(0, FileUniqueStore::fromLines);

    private static final Gson GSON = SavedJson.GSON;

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;

    public FileUniqueStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
        saving = new Saving(errors);
    }

    @Override
    public Map<String, List<UUID>> load() {
        SavedJson.dropEmpty(file, errors);
        Map<String, List<UUID>> holders = new HashMap<>();
        JsonEntries.read(
                        save,
                        file,
                        "holder",
                        entry -> {
                            Held held = GSON.fromJson(entry, Held.class);
                            Guard.notNull(held.name(), "name");
                            Guard.notNull(held.holder(), "holder");
                            return held;
                        },
                        errors)
                // One entry for each holder of a power.
                .forEach(held -> holders.computeIfAbsent(held.name(), name -> new ArrayList<>())
                        .add(held.holder()));
        return holders;
    }

    @Override
    public void save(Map<String, List<UUID>> holders) {
        List<Held> held = holders.entrySet().stream()
                .flatMap(entry -> entry.getValue().stream().map(holder -> new Held(entry.getKey(), holder)))
                .toList();
        saving.write(save, () -> GSON.toJson(held), "who holds what", file);
    }

    private static String fromLines(String text) {
        JsonArray holders = new JsonArray();
        text.lines()
                .map(line -> line.split("\t"))
                .filter(part -> part.length == 2)
                .forEach(part -> {
                    JsonObject held = new JsonObject();
                    held.addProperty("name", part[0]);
                    held.addProperty("holder", part[1]);
                    holders.add(held);
                });
        return holders.toString();
    }
}
