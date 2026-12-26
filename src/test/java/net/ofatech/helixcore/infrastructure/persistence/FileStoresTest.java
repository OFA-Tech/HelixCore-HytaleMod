package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.model.world.Home;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A save that fails part of the way leaves the last good file as it was, and what cannot be read is not lost. */
class FileStoresTest {

    private static final UUID ANA = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID BO = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private final List<String> problems = new ArrayList<>();
    private final BiConsumer<String, Throwable> errors = (message, cause) -> problems.add(message);

    // A folder with something in it stands where the new file is written, so the write fails.
    private void breakTheNextSaveOf(Path file) throws IOException {
        Files.createDirectories(file.resolveSibling(file.getFileName() + ".tmp").resolve("in-the-way"));
    }

    @Test
    void homesSurviveAFailedSave() throws IOException {
        Path file = folder.resolve("homes.json");
        JsonHomeStore store = new JsonHomeStore(saves.file(file, SavedJson.FORMAT), file, errors);
        Home home = new Home(ANA, "world", 1, 2, 3, 4, Set.of(BO), Set.of(5L), 1, 2, Map.of());
        store.save(List.of(home));
        breakTheNextSaveOf(file);

        store.save(List.of());

        assertThat(store.load()).containsExactly(home);
        assertThat(problems).hasSize(1);
    }

    @Test
    void attributeValuesAreKeptAndADamagedOneIsSkipped() throws IOException {
        Path file = folder.resolve("attribute-maximums.json");
        JsonMaximumStore store = new JsonMaximumStore(saves.file(file, SavedJson.FORMAT), file, errors);
        var one = new net.ofatech.helixcore.domain.model.progress.Leveling.Maximum("demo:agility", "demo:speed", -0.5);
        store.save(List.of(one));
        assertThat(store.load()).containsExactly(one);
        breakTheNextSaveOf(file);

        assertThat(store.save(List.of())).isFalse();
        assertThat(store.load()).containsExactly(one);

        Path other = folder.resolve("damaged.json");
        Files.writeString(
                other,
                "[{\"attributeId\": \"x\"}, "
                        + "{\"attributeId\": \"demo:agility\", \"traitId\": \"demo:speed\", \"bonus\": -0.5}]");
        assertThat(new JsonMaximumStore(saves.file(other, SavedJson.FORMAT), other, errors).load())
                .containsExactly(one);
        assertThat(problems).hasSize(2);
    }

    @Test
    void bondsSurviveAFailedSave() throws IOException {
        Path file = folder.resolve("bonds.json");
        JsonBondStore store = new JsonBondStore(saves.file(file, SavedJson.FORMAT), file, errors);
        Bond bond = new Bond("demo:friendship", ANA, BO, 100, -1);
        store.save(List.of(bond));
        breakTheNextSaveOf(file);

        store.save(List.of());

        assertThat(store.load()).containsExactly(bond);
        assertThat(problems).hasSize(1);
    }

    @Test
    void oneDamagedHomeIsReportedAndTheOthersLoad() throws IOException {
        Path file = folder.resolve("homes.json");
        String saved = """
                [{"owner":"%1$s","world":"one"}, {"owner":"nobody","world":"two"}, {"world":"three"},
                 {"owner":"%2$s","world":"four"}]""".formatted(ANA, BO);
        Files.writeString(file, saved);

        assertThat(new JsonHomeStore(saves.file(file, SavedJson.FORMAT), file, errors).load())
                .extracting(Home::world)
                .containsExactly("one", "four");
        assertThat(problems).hasSize(2);
        assertThat(problems.get(0)).contains("number 2");
        assertThat(problems.get(1)).contains("number 3");
        assertThat(folder.resolve("homes.json.v0")).hasContent(saved);
    }

    @Test
    void oneDamagedBondIsReportedAndTheOthersLoad() throws IOException {
        Path file = folder.resolve("bonds.json");
        String saved = """
                [{"kind":"a","first":"%1$s","second":"%2$s"}, {"kind":"b","first":7,"second":"%2$s"},
                 {"kind":"c","first":"%1$s"}, {"kind":"d","first":"%2$s","second":"%1$s"}]""".formatted(ANA, BO);
        Files.writeString(file, saved);

        assertThat(new JsonBondStore(saves.file(file, SavedJson.FORMAT), file, errors).load())
                .extracting(Bond::kind)
                .containsExactly("a", "d");
        assertThat(problems).hasSize(2);
        assertThat(folder.resolve("bonds.json.v0")).hasContent(saved);
    }

    // The next save would otherwise replace the only copy of what could not be read.
    @Test
    void flagsThatCannotBeReadAreKeptBeside() throws IOException {
        Path file = folder.resolve("flags.txt");
        byte[] saved = {'a', '\n', (byte) 0xC3, '\n'};
        Files.write(file, saved);

        new FileFlagStore(saves.file(file, FileFlagStore.FORMAT), file, errors).load();

        assertThat(saves.damaged()).isEqualTo(1);
    }

    @Test
    void aHolderThatCannotBeReadIsKeptBesideAndTheOthersLoad() throws IOException {
        Path file = folder.resolve("uniques.tsv");
        String saved = "demo:crown\tnobody\ndemo:ring\t" + BO;
        Files.writeString(file, saved);

        assertThat(new FileUniqueStore(saves.file(file, FileUniqueStore.FORMAT), file, errors).load())
                .containsExactly(Map.entry("demo:ring", List.of(BO)));
        assertThat(problems).hasSize(1);
        assertThat(folder.resolve("uniques.tsv.v0")).hasContent(saved);
    }

    @Test
    void flagsSurviveAFailedSave() throws IOException {
        Path file = folder.resolve("flags.txt");
        FileFlagStore store = new FileFlagStore(saves.file(file, FileFlagStore.FORMAT), file, errors);
        store.save(Set.of("dragon-slain"));
        breakTheNextSaveOf(file);

        store.save(Set.of());

        assertThat(store.load()).containsExactly("dragon-slain");
        assertThat(problems).hasSize(1);
    }

    @Test
    void holdersSurviveAFailedSave() throws IOException {
        Path file = folder.resolve("uniques.tsv");
        FileUniqueStore store = new FileUniqueStore(saves.file(file, FileUniqueStore.FORMAT), file, errors);
        store.save(Map.of("demo:crown", List.of(ANA, BO)));
        breakTheNextSaveOf(file);

        store.save(Map.of());

        assertThat(store.load()).containsExactly(Map.entry("demo:crown", List.of(ANA, BO)));
        assertThat(problems).hasSize(1);
    }
}
