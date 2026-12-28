package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.ofatech.controlcore.api.Save;

/** Reads a saved list one entry at a time, so a damaged one does not take the others with it. */
final class JsonEntries {

    private static final Gson GSON = SavedJson.GSON;

    private JsonEntries() {}

    /**
     * @param save the saved list
     * @param file where it is, to keep a copy and to name it in a report
     * @param one what an entry is called in a report, such as {@code group}
     * @param entry reads one entry, or throws when it is damaged
     * @param errors receives each entry that could not be read, or the whole file
     * @return what could be read; when something could not, the file is also kept beside itself
     */
    static <T> List<T> read(
            Save save, Path file, String one, Function<JsonElement, T> entry, BiConsumer<String, Throwable> errors) {
        // Empty also when ControlCore protects the save or moved it aside; it reports that itself.
        Optional<String> json = save.read();
        if (json.isEmpty()) {
            return List.of();
        }
        JsonArray saved;
        try {
            saved = GSON.fromJson(json.get(), JsonArray.class);
        } catch (RuntimeException e) {
            SafeFile.keepBroken(file, e);
            errors.accept("Could not read the " + one + "s in " + file + "; starting with none", e);
            return List.of();
        }
        return each(
                saved == null ? new JsonArray() : saved,
                file,
                one,
                entry,
                errors,
                (element, cause) -> SafeFile.keepBroken(file, cause));
    }

    /**
     * Reads the entries of a list; the parameters are those of {@link #read}.
     *
     * @param damaged receives each entry that could not be read, and why
     */
    static <T> List<T> each(
            JsonArray saved,
            Path file,
            String one,
            Function<JsonElement, T> entry,
            BiConsumer<String, Throwable> errors,
            BiConsumer<JsonElement, RuntimeException> damaged) {
        List<T> read = new ArrayList<>();
        for (int index = 0; index < saved.size(); index++) {
            JsonElement element = saved.get(index);
            if (element.isJsonNull()) {
                continue;
            }
            try {
                read.add(entry.apply(element));
            } catch (RuntimeException e) {
                damaged.accept(element, e);
                errors.accept("Could not read the " + one + " " + nameOf(element, index) + " in " + file, e);
            }
        }
        return read;
    }

    private static String nameOf(JsonElement entry, int index) {
        return entry.isJsonObject() && entry.getAsJsonObject().has("name")
                ? entry.getAsJsonObject().get("name").toString()
                : "number " + (index + 1);
    }
}
