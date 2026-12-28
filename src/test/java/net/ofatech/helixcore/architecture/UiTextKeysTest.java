package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The client refuses to join a world when a .ui file names a text key with anything but letters, digits and dots. */
class UiTextKeysTest {

    // A % after a digit is a percentage, not a key.
    private static final Pattern KEY = Pattern.compile("(?<![0-9])%([^;,)\"\\s]+)");

    @Test
    void uiTextKeysAreOnlyLettersDigitsAndDots() throws IOException {
        List<String> wrong = new ArrayList<>();
        int files = 0;
        try (Stream<Path> walk = Files.walk(Path.of("src/main/resources"))) {
            for (Path file :
                    walk.filter(path -> path.toString().endsWith(".ui")).toList()) {
                files++;
                Matcher found = KEY.matcher(Files.readString(file));
                while (found.find()) {
                    if (!found.group(1).matches("[A-Za-z0-9.]+")) {
                        wrong.add(file.getFileName() + ": " + found.group(1));
                    }
                }
            }
        }
        assertThat(files).isPositive();
        assertThat(wrong).isEmpty();
    }
}
