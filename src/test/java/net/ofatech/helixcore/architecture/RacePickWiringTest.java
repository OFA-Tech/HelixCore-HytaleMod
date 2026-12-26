package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** That /hx-race-pick refuses a character with DNA, read from the source: Main needs the game to run. */
class RacePickWiringTest {

    @Test
    void theCommandRefusesACharacterWithDnaBeforeItOpensThePicker() throws IOException {
        String main = Files.readString(Path.of("src/main/java/net/ofatech/helixcore/Main.java"))
                .replaceAll("\\s+", " ")
                .replace("( ", "(");

        assertThat(main)
                .containsPattern(
                        "\"hx-race-pick\",[^{]*\\{ if \\(!genetics\\.of\\(player\\)\\.genome\\(\\)\\.pairs\\(\\)"
                                + "\\.isEmpty\\(\\)\\) \\{ return [^}]*helixcore\\.command\\.has_dna[^}]*\\} picker\\.open\\(");
    }
}
