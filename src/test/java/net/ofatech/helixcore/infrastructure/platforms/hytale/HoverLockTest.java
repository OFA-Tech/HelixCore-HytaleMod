package net.ofatech.helixcore.infrastructure.platforms.hytale;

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

/**
 * A binding locks the page until the server answers unless it says not to, and a hover often has nothing to
 * answer.
 */
class HoverLockTest {

    private static final Pattern HOVER =
            Pattern.compile("addEventBinding\\(\\s*CustomUIEventBindingType\\.\\w*Mouse(Entered|Exited)\\b[^;]*;");

    @Test
    void noHoverLocksThePage() throws IOException {
        List<Path> sources;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            sources = files.filter(Files::isRegularFile).toList();
        }
        List<String> bindings = new ArrayList<>();
        for (Path file : sources) {
            Matcher found = HOVER.matcher(Files.readString(file));
            while (found.find()) {
                bindings.add(file.getFileName() + " " + found.group());
            }
        }

        assertThat(bindings)
                .isNotEmpty()
                .allSatisfy(binding -> assertThat(binding).containsPattern(",\\s*false\\);$"));
    }
}
