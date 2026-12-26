package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Cells;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonCellStoreTest {

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();

    private JsonCellStore store() {
        return new JsonCellStore(
                saves.file(folder.resolve("decided.json"), JsonCellStore.FORMAT), (message, error) -> {});
    }

    @Test
    void cellsComeBackWithPlantsWrittenOrNotYet() {
        assertThat(store().load()).contains(Cells.NONE);
        var plant = new Plant(new BlockSpot("default", 1, 70, 2), "Plant_Grass_Lush");
        var cells = new Cells(
                Set.of("default:0:0"),
                Map.of(
                        "default:1:0", new Cells.Waiting("default", 250, 3, List.of(plant)),
                        "default:2:0", new Cells.Waiting("default", 450, 3, null)));

        assertThat(store().save(cells)).isTrue();
        saves.restart();

        assertThat(store().load()).contains(cells);
    }

    @Test
    void aDamagedFileStopsFoundingAndIsLeftAlone() throws IOException {
        Files.writeString(folder.resolve("decided.json"), "{\"decided\":");

        JsonCellStore store = store();

        assertThat(store.load()).isEmpty();
        assertThat(store.save(Cells.NONE)).isFalse();
    }

    @Test
    void aSaveThatKeepsFailingIsReportedOnceUntilOneWorks() throws IOException {
        var reported = new java.util.ArrayList<String>();
        var store = new JsonCellStore(
                saves.file(folder.resolve("decided.json"), JsonCellStore.FORMAT),
                (message, error) -> reported.add(message));
        store.load();
        Path blocked = folder.resolve("decided.json");
        Files.createDirectories(blocked.resolve("in the way"));

        for (int i = 0; i < 3; i++) {
            assertThat(store.save(Cells.NONE)).isFalse();
        }
        assertThat(reported).hasSize(1);

        Files.delete(blocked.resolve("in the way"));
        Files.delete(blocked);
        assertThat(store.save(Cells.NONE)).isTrue();
        Files.delete(blocked);
        Files.createDirectories(blocked.resolve("in the way"));
        assertThat(store.save(Cells.NONE)).isFalse();
        assertThat(reported).hasSize(2);
    }
}
