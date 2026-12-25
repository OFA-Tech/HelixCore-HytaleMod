package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.rival.Rival;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonRivalStoreTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final UUID BODY = new UUID(0, 2);

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private final List<String> problems = new ArrayList<>();
    private Path file;

    @BeforeEach
    void file() {
        file = folder.resolve("rivals.json");
    }

    private JsonRivalStore open() {
        return new JsonRivalStore(saves.file(file, SavedJson.FORMAT), file, (message, cause) -> problems.add(message));
    }

    private static Rival away(long id) {
        return Rival.made(new UUID(1, id), ANA, "Example_Role", "Grak", 7, NOW);
    }

    @Test
    void everyStateComesBackAsItWas() {
        Rival coming = away(2).coming(NOW.plusSeconds(60));
        Rival out = away(3).coming(NOW).out(BODY, 7, NOW).fought();
        Rival scarred = away(4).coming(NOW)
                .out(BODY, 7, NOW)
                .fought()
                .struckDown(2, Map.of("Fire", 1.0), NOW)
                .coming(NOW)
                .out(BODY, 7, NOW)
                .won(NOW);

        assertThat(open().save(List.of(away(1).sentAfter(), coming, out, scarred), List.of()))
                .isTrue();
        saves.restart();

        assertThat(open().load()).containsExactly(away(1).sentAfter(), coming, out, scarred);
        assertThat(problems).isEmpty();
    }

    @Test
    void aFailedSaveIsSaidAndLeavesTheLastGoodFile() throws IOException {
        open().save(List.of(away(1)), List.of());
        Files.createDirectories(folder.resolve("rivals.json.tmp").resolve("in-the-way"));

        assertThat(open().save(List.of(), List.of())).isFalse();

        assertThat(open().load()).containsExactly(away(1));
        assertThat(problems).hasSize(1);
    }

    @Test
    void oneDamagedRivalIsReportedAndTheOthersLoad() throws IOException {
        open().save(List.of(away(1), away(2), away(3)), List.of());
        String text = Files.readString(file);
        String second = new UUID(1, 2).toString();
        assertThat(text).contains(second);
        Files.writeString(file, text.replace(second, "nobody"));
        saves.restart();

        assertThat(open().load()).containsExactly(away(1), away(3));
        assertThat(problems).hasSize(1);
        assertThat(problems.getFirst()).contains("rival").contains("Grak");
    }

    @Test
    void rewardsOwedComeBackBesideTheRivals() {
        var owed = new net.ofatech.helixcore.domain.model.rival.Owed(new UUID(1, 9), ANA, "Example_Role", "Grak");
        open().save(List.of(away(1)), List.of(owed));
        saves.restart();

        JsonRivalStore store = open();
        assertThat(store.load()).containsExactly(away(1));
        assertThat(store.owed()).containsExactly(owed);

        store.save(List.of(away(1)), List.of());
        saves.restart();
        JsonRivalStore without = open();
        without.load();
        assertThat(without.owed()).as("a file with no rewards in it").isEmpty();
        assertThat(problems).isEmpty();
    }
}
