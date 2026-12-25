package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.individual.Individual;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonIndividualStoreTest {

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();

    private JsonIndividualStore store() {
        return new JsonIndividualStore(
                file -> saves.file(file, JsonIndividualStore.FORMAT), folder, (message, error) -> {});
    }

    private static Individual some(String name) {
        return new Individual(UUID.randomUUID(), UUID.randomUUID(), "wolf", name, null);
    }

    private Path file(Individual individual) {
        return folder.resolve(individual.id() + ".json");
    }

    @Test
    void whatIsSavedComesBackAfterARestartAndADeletedOneDoesNot() {
        Individual kept = some("Rex");
        Individual gone = some(null);
        JsonIndividualStore store = store();
        store.load();
        assertThat(store.save(kept)).isTrue();
        assertThat(store.save(gone)).isTrue();
        assertThat(store.delete(gone.id())).isTrue();
        saves.restart();

        assertThat(store().load()).containsExactly(kept);
    }

    @Test
    void aDamagedOrNewerFileIsCountedOnEveryStartAndDoesNotStopTheOthers() throws IOException {
        Individual good = some("Rex");
        Individual damaged = some("Bo");
        Individual newer = some("Cy");
        store().save(good);
        Files.writeString(file(damaged), "not json at all");
        Files.writeString(file(newer), "{\"version\":99,\"data\":{}}");

        for (int start = 0; start < 2; start++) {
            saves.restart();
            JsonIndividualStore store = store();
            assertThat(store.load()).containsExactly(good);
            assertThat(store.broken()).containsExactlyInAnyOrder(damaged.id(), newer.id());
        }
    }

    @Test
    void anEntryThatIsNotARecordIsBrokenAndLeftAsItIs() throws IOException {
        Individual other = some("Rex");
        saves.file(file(other), JsonIndividualStore.FORMAT).write("{\"id\":null}");
        String before = Files.readString(file(other));

        JsonIndividualStore store = store();

        assertThat(store.load()).isEmpty();
        assertThat(store.broken()).containsExactly(other.id());
        assertThat(Files.readString(file(other))).isEqualTo(before);
    }
}
