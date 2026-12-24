package net.ofatech.helixcore.infrastructure.platforms.hytale;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Checks what can be checked of the sample encounter without the game: that every phase leads somewhere. */
class SampleEncounterTest {

    private static final Path SAMPLE =
            Path.of("src/main/resources/Server/EncounterManager/HelixCore/HelixCore_Sample_Skeleton.json");

    private final Set<String> handled = new TreeSet<>();
    private final Set<String> entered = new TreeSet<>();
    private final Set<String> rewards = new TreeSet<>();

    private void read(JsonElement element, String parent) {
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(child -> read(child, parent));
        } else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            String type = object.has("Type") ? object.get("Type").getAsString() : "";
            if (type.equals("State")) {
                (parent.equals("Sensor") ? handled : entered)
                        .add(object.get("State").getAsString());
            } else if (type.equals("HelixReward")) {
                rewards.add(object.get("Reward").getAsString());
            }
            if (object.has("_ExportStates")) {
                object.getAsJsonArray("_ExportStates").forEach(state -> entered.add(state.getAsString()));
            }
            object.entrySet().forEach(entry -> read(entry.getValue(), entry.getKey()));
        }
    }

    @Test
    void everyPhaseIsReachedAndHandled() throws IOException {
        JsonObject sample = JsonParser.parseString(Files.readString(SAMPLE)).getAsJsonObject();
        entered.add(sample.get("StartState").getAsString());
        read(sample, "");

        assertThat(entered).isEqualTo(handled).contains("Phase_1", "Phase_2", "Complete");
        assertThat(rewards).containsExactly("helixcore:sample-skeleton");
        assertThat(sample.get("CleanupOnRemove").getAsBoolean()).isTrue();
    }
}
