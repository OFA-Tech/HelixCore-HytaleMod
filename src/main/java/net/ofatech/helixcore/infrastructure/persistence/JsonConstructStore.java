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

/** Keeps the conjured blocks still standing, so a restart does not leave them in the world for ever. */
public final class JsonConstructStore {

    /**
     * One block.
     *
     * @param name the block's type
     * @param until the millisecond (since 1970) it is due to go
     */
    public record Block(String world, int x, int y, int z, String name, long until) {}

    /** Version 0 was a text file: six values a line, with tabs between them. */
    public static final SaveFormat FORMAT = SaveFormat.version(1).upgrade(0, JsonConstructStore::fromLines);

    private static final Gson GSON = new Gson();

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;

    public JsonConstructStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
    }

    public List<Block> load() {
        SavedJson.dropEmpty(file, errors);
        return JsonEntries.read(
                save,
                file,
                "construct",
                entry -> {
                    Block block = GSON.fromJson(entry, Block.class);
                    Guard.notNull(block.world(), "world");
                    Guard.notNull(block.name(), "name");
                    return block;
                },
                errors);
    }

    public void save(List<Block> blocks) {
        SavedJson.write(save, GSON.toJson(blocks), "the constructs left standing", file, errors);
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
