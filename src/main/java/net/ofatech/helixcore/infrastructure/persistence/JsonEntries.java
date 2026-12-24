package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Reads a saved list one entry at a time, so a damaged one does not take the others with it. */
final class JsonEntries {

    private static final Gson GSON = new Gson();

    private JsonEntries() {}

    /**
     * @param file the saved list
     * @param one what an entry is called in a report, such as {@code group}
     * @param entry reads one entry, or throws when it is damaged
     * @param errors receives each entry that could not be read, or the whole file
     * @return what could be read; when something could not, the file is also kept beside itself
     */
    static <T> List<T> read(
            Path file, String one, Function<JsonElement, T> entry, BiConsumer<String, Throwable> errors) {
        List<T> read = new ArrayList<>();
        if (!Files.exists(file)) {
            return read;
        }
        JsonArray saved;
        try {
            saved = GSON.fromJson(Files.readString(file), JsonArray.class);
        } catch (IOException | RuntimeException e) {
            SafeFile.keepBroken(file, e);
            errors.accept("Could not read the " + one + "s in " + file + "; starting with none", e);
            return read;
        }
        for (int index = 0; saved != null && index < saved.size(); index++) {
            JsonElement element = saved.get(index);
            if (element.isJsonNull()) {
                continue;
            }
            try {
                read.add(entry.apply(element));
            } catch (RuntimeException e) {
                SafeFile.keepBroken(file, e);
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
