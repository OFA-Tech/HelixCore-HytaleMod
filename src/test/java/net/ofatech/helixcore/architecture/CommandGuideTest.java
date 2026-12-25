package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The guide names the commands there are, and all of them. */
class CommandGuideTest {

    private static Set<String> names(String pattern, String... files) throws IOException {
        Set<String> found = new TreeSet<>();
        for (String file : files) {
            Pattern.compile(pattern)
                    .matcher(Files.readString(Path.of(file)))
                    .results()
                    .forEach(result -> found.add(result.group(1)));
        }
        return found;
    }

    @Test
    void theGuideAndTheGameHaveTheSameCommands() throws IOException {
        // A command's name as a whole string is its registration; everywhere else it is written with a slash.
        Set<String> registered = names(
                "\"(hx-[a-z-]+)\"",
                "src/main/java/net/ofatech/helixcore/Main.java",
                "src/main/java/net/ofatech/helixcore/application/runtime/HelixCommands.java");
        Set<String> written = names("/(hx-[a-z-]+)", "wiki/Commands.md");

        assertThat(written).as("in the guide, not in the game").isSubsetOf(registered);
        assertThat(registered).as("in the game, not in the guide").isSubsetOf(written);
    }
}
