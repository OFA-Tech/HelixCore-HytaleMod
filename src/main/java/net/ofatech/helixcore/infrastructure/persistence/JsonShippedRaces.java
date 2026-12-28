package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;

/** When HelixCore first ran with races of its own, to tell new players from those already there. */
public final class JsonShippedRaces {

    public static final SaveFormat FORMAT = SaveFormat.version(1);

    private static final Gson GSON = SavedJson.GSON;

    private JsonShippedRaces() {}

    /**
     * @return the kept time; {@code now} on the first run, which is then kept. A file that cannot be read is left
     *     alone and reads as {@code now}, so nobody already on the server is asked.
     */
    public static Instant since(Save save, Instant now, BiConsumer<String, Throwable> errors) {
        try {
            Optional<String> json = save.read();
            if (json.isPresent()) {
                return Instant.parse(
                        (String) GSON.fromJson(json.get(), Map.class).get("since"));
            }
            // ControlCore refuses this write for a file it could not read, which leaves the file as it was.
            save.write(GSON.toJson(Map.of("since", now.toString())))
                    .onFailure(error -> errors.accept(
                            "Could not save when the races arrived", new IllegalStateException(error.code())));
        } catch (RuntimeException e) {
            errors.accept("Could not read when the races arrived", e);
        }
        return now;
    }
}
