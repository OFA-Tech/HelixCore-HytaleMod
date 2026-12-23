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

/** A save that fails part of the way must leave the last good file as it was. */
class FileStoresTest {

    private static final UUID ANA = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID BO = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @TempDir
    Path folder;

    private final List<String> problems = new ArrayList<>();
    private final BiConsumer<String, Throwable> errors = (message, cause) -> problems.add(message);

    // A folder with something in it stands where the new file is written, so the write fails.
    private void breakTheNextSaveOf(Path file) throws IOException {
        Files.createDirectories(file.resolveSibling(file.getFileName() + ".tmp").resolve("in-the-way"));
    }

    @Test
    void homesSurviveAFailedSave() throws IOException {
        Path file = folder.resolve("homes.json");
        JsonHomeStore store = new JsonHomeStore(file, errors);
        Home home = new Home(ANA, "world", 1, 2, 3, 4, Set.of(BO), Set.of(5L), 1, 2, Map.of());
        store.save(List.of(home));
        breakTheNextSaveOf(file);

        store.save(List.of());

        assertThat(store.load()).containsExactly(home);
        assertThat(problems).hasSize(1);
    }

    @Test
    void bondsSurviveAFailedSave() throws IOException {
        Path file = folder.resolve("bonds.json");
        JsonBondStore store = new JsonBondStore(file, errors);
        Bond bond = new Bond("demo:friendship", ANA, BO, 100, -1);
        store.save(List.of(bond));
        breakTheNextSaveOf(file);

        store.save(List.of());

        assertThat(store.load()).containsExactly(bond);
        assertThat(problems).hasSize(1);
    }

    @Test
    void flagsSurviveAFailedSave() throws IOException {
        Path file = folder.resolve("flags.txt");
        FileFlagStore store = new FileFlagStore(file, errors);
        store.save(Set.of("dragon-slain"));
        breakTheNextSaveOf(file);

        store.save(Set.of());

        assertThat(store.load()).containsExactly("dragon-slain");
        assertThat(problems).hasSize(1);
    }

    @Test
    void holdersSurviveAFailedSave() throws IOException {
        Path file = folder.resolve("uniques.tsv");
        FileUniqueStore store = new FileUniqueStore(file, errors);
        store.save(Map.of("demo:crown", ANA));
        breakTheNextSaveOf(file);

        store.save(Map.of());

        assertThat(store.load()).containsExactly(Map.entry("demo:crown", ANA));
        assertThat(problems).hasSize(1);
    }
}
