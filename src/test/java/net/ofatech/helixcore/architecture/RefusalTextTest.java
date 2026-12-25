package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** A player reads a refusal in their language: through Refusals, never by its English description. */
class RefusalTextTest {

    // Builds a new refusal out of another one; nobody reads it there.
    private static final String REBUILDS = "EquipmentService.java";
    private static final Pattern ENGLISH = Pattern.compile("error\\(\\)\\s*\\.description\\(\\)");

    @Test
    void noRefusalIsShownInEnglishOnly() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/net/ofatech/helixcore"))) {
            List<String> english = files.filter(file -> file.toString().endsWith(".java"))
                    .filter(file -> !file.endsWith(REBUILDS))
                    .filter(file -> ENGLISH.matcher(read(file)).find())
                    .map(file -> file.getFileName().toString())
                    .toList();

            assertThat(english).isEmpty();
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
