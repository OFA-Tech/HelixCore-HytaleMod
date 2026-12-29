package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonLostStoreTest {

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();

    private JsonLostStore store() {
        return new JsonLostStore(saves.file(folder.resolve("lost.json"), JsonLostStore.FORMAT), (message, error) -> {});
    }

    @Test
    void whatWasFiledComesBack() {
        assertThat(store().load()).contains(Map.of());

        assertThat(store().save(Map.of("mymod:kobold", 12L, "mymod:elf", -1L))).isTrue();
        saves.restart();

        assertThat(store().load()).contains(Map.of("mymod:kobold", 12L, "mymod:elf", -1L));
    }

    @Test
    void aDamagedFileIsLeftAlone() throws IOException {
        Files.writeString(folder.resolve("lost.json"), "{\"races\":");

        JsonLostStore store = store();

        assertThat(store.load()).isEmpty();
        assertThat(store.save(Map.of())).isFalse();
    }
}
