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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileForgottenStoreTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final Instant THEN = Instant.parse("2026-12-24T12:00:00Z");

    @TempDir
    Path folder;

    private final List<String> problems = new ArrayList<>();

    private FileForgottenStore store() {
        Path file = folder.resolve("forgotten.json");
        return new FileForgottenStore(
                new TestSaves().file(file, SavedJson.FORMAT), file, (message, cause) -> problems.add(message));
    }

    @Test
    void whoWasForgottenComesBack() {
        assertThat(store().load()).isEmpty();

        store().save(Map.of(ANA, THEN));

        assertThat(store().load()).isEqualTo(Map.of(ANA, THEN));
        assertThat(problems).isEmpty();
    }

    @Test
    void aDamagedEntryDoesNotLoseTheOthers() throws IOException {
        Files.writeString(
                folder.resolve("forgotten.json"),
                "[{\"player\":\"nobody\",\"at\":\"2026-12-24T12:00:00Z\"},{\"player\":\"" + ANA
                        + "\",\"at\":\"2026-12-24T12:00:00Z\"}]");

        assertThat(store().load()).isEqualTo(Map.of(ANA, THEN));
        assertThat(problems).hasSize(1);
    }
}
