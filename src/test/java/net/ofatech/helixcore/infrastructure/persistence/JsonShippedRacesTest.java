package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonShippedRacesTest {

    private static final Instant FIRST = Instant.parse("2026-12-28T10:00:00Z");
    private static final Instant LATER = Instant.parse("2027-01-05T10:00:00Z");

    @TempDir
    Path folder;

    private Instant since(Instant now) {
        var save = new TestSaves().file(folder.resolve("shipped-races.json"), JsonShippedRaces.FORMAT);
        return JsonShippedRaces.since(save, now, (message, cause) -> {});
    }

    @Test
    void theFirstRunIsKept() {
        assertThat(since(FIRST)).isEqualTo(FIRST);
        assertThat(since(LATER)).isEqualTo(FIRST);
    }

    @Test
    void aDamagedFileIsLeftAloneAndNobodyFromBeforeIsAsked() throws IOException {
        Files.writeString(folder.resolve("shipped-races.json"), "not json");

        assertThat(since(LATER)).isEqualTo(LATER);
        assertThat(Files.readString(folder.resolve("shipped-races.json"))).isEqualTo("not json");
    }
}
