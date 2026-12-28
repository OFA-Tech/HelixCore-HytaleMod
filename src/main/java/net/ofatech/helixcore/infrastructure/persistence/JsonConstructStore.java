package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.action.ConstructBlock;
import net.ofatech.helixcore.domain.ports.ConstructStore;

/** Keeps the conjured blocks still standing, so a restart does not leave them in the world for ever. */
public final class JsonConstructStore implements ConstructStore {

    /** Version 0 was a text file: six values a line, with tabs between them. */
    public static final SaveFormat FORMAT = SaveFormat.version(1).upgrade(0, JsonConstructStore::fromLines);

    private static final Gson GSON = SavedJson.GSON;

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;

    public JsonConstructStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
        saving = new Saving(errors);
    }

    @Override
    public List<ConstructBlock> load() {
        SavedJson.dropEmpty(file, errors);
        return JsonEntries.read(
                save,
                file,
                "construct",
                entry -> {
                    ConstructBlock block = GSON.fromJson(entry, ConstructBlock.class);
                    Guard.notNull(block.world(), "world");
                    Guard.notNull(block.name(), "name");
                    return block;
                },
                errors);
    }

    @Override
    public void save(List<ConstructBlock> blocks) {
        saving.write(save, () -> GSON.toJson(blocks), "the constructs left standing", file);
    }

    // The numbers stay text here: Gson reads them as numbers, and a damaged one is reported by the load.
    private static String fromLines(String text) {
        JsonArray blocks = new JsonArray();
        text.lines()
                .map(line -> line.split("\t"))
                .filter(part -> part.length == 6)
                .forEach(part -> {
                    JsonObject block = new JsonObject();
                    block.addProperty("world", part[0]);
                    block.addProperty("x", part[1]);
                    block.addProperty("y", part[2]);
                    block.addProperty("z", part[3]);
                    block.addProperty("name", part[4]);
                    block.addProperty("until", part[5]);
                    blocks.add(block);
                });
        return blocks.toString();
    }
}
