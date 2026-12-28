package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;

/** What every save of the mod shares. ControlCore keeps the version number and the copy made before an upgrade. */
public final class SavedJson {

    /** For what was already JSON before saves had a version number. */
    public static final SaveFormat FORMAT = SaveFormat.version(1).upgrade(0, old -> old);

    /**
     * The one Gson of the saves. The server's Gson has no adapters for {@code java.time}, and may not read its fields,
     * so a type that holds an Instant cannot even be looked at without this one.
     */
    static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(
                    Instant.class,
                    new TypeAdapter<Instant>() {
                        @Override
                        public void write(JsonWriter out, Instant value) throws IOException {
                            out.value(value.toString());
                        }

                        @Override
                        public Instant read(JsonReader in) throws IOException {
                            return Instant.parse(in.nextString());
                        }
                    }.nullSafe())
            .create();

    private SavedJson() {}

    /** Removes the empty file older versions left when there was nothing to keep; ControlCore would call it damaged. */
    static void dropEmpty(Path file, BiConsumer<String, Throwable> errors) {
        try {
            if (Files.exists(file) && Files.size(file) == 0) {
                Files.delete(file);
            }
        } catch (IOException e) {
            errors.accept("Could not remove the empty file " + file, e);
        }
    }

    /**
     * @return whether it was saved; if not, {@code errors} was told
     */
    static boolean write(Save save, String json, String what, Path file, BiConsumer<String, Throwable> errors) {
        return save.write(json)
                .onFailure(error -> errors.accept(
                        "Could not save " + what + " to " + file, new IllegalStateException(error.code())))
                .isSuccess();
    }
}
