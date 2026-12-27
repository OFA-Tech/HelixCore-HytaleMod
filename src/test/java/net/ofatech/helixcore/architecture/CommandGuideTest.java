package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The guide names the commands there are, all of them, and says which are for admins. */
class CommandGuideTest {

    private static final String[] SOURCES = {
        "src/main/java/net/ofatech/helixcore/Main.java",
        "src/main/java/net/ofatech/helixcore/application/runtime/HelixCommands.java"
    };

    private static final String TEXT = "\"(?:[^\"\\\\]|\\\\.)*\"(?:\\s*\\+\\s*\"(?:[^\"\\\\]|\\\\.)*\")*";

    // Only what ends at the command registry: HxCommand itself, and the helpers that build one.
    private static final Pattern REGISTRATION = Pattern.compile("(?:new HxCommand"
            + "|(?<![\\w.])(?:command|slowCommand|groupCommand|diplomacyCommand|contractCommand)"
            + "|commands\\.add)\\(\\s*\"(hx-[a-z-]+)\",\\s*" + TEXT
            + "(?:,\\s*(null|admin|(?:HelixCommands\\.)?ADMIN|ENCOUNTERS|RIVALS)\\b)?");

    /** Every registered command, with the right it asks for; empty if it asks for none. */
    private static Map<String, String> registered() throws IOException {
        Map<String, String> found = new TreeMap<>();
        for (String file : SOURCES) {
            REGISTRATION
                    .matcher(Files.readString(Path.of(file)))
                    .results()
                    .forEach(result -> found.put(
                            result.group(1),
                            result.group(2) == null || result.group(2).equals("null")
                                    ? ""
                                    : result.group(2)
                                            .replace("HelixCommands.", "")
                                            .replace("admin", "ADMIN")));
        }
        return found;
    }

    @Test
    void onlyAnAdminMayListOrSwitchAbilityGroups() throws java.io.IOException {
        assertThat(java.nio.file.Files.readString(
                        java.nio.file.Path.of("src/main/java/net/ofatech/helixcore/Main.java")))
                .containsPattern("\\\"hx-ability-groups\\\",\\s*\\\"[^\\\"]*\\\",\\s*HelixCommands\\.ADMIN,");
    }

    @Test
    void everyCommandBuiltIsHandedToTheRegistry() throws IOException {
        String main = Files.readString(Path.of(SOURCES[0]));
        long built = Pattern.compile("new HxCommand\\(").matcher(main).results().count();
        long handed = Pattern.compile("(?<![\\w.])register\\(\\s*new HxCommand\\(")
                .matcher(main)
                .results()
                .count();

        assertThat(handed).isEqualTo(built).isPositive();
    }

    // Hytale refuses a command typed without a required argument, so an optional one must be an option.
    @Test
    void theCreatureOfGearCollectIsAnOptionAndTheGuideWritesItSo() throws IOException {
        assertThat(Files.readString(Path.of(SOURCES[0])))
                .containsPattern("\"hx-gear-collect\",\\s*" + TEXT
                        + ",\\s*null,\\s*java\\.util\\.List\\.of\\(\\),\\s*java\\.util\\.List\\.of\\(\"creature\"\\)");
        for (String file : new String[] {"wiki/Commands.md", "docs/screens.md"}) {
            assertThat(Files.readString(Path.of(file)))
                    .as(file)
                    .contains("`/hx-gear-collect [--creature=name]`")
                    .doesNotContainPattern("`/hx-[a-z-]+ [^`]*\\[(?!--)");
        }
    }

    @Test
    void everyCommandHasARowNamingItsScreen() throws IOException {
        // Only register(HxCommand) may reach the registry: it also puts the command on the Actions tab.
        assertThat(Pattern.compile("registerCommand\\(")
                        .matcher(Files.readString(Path.of(SOURCES[0])))
                        .results())
                .hasSize(1);
        Set<String> rows = new TreeSet<>();
        Pattern row = Pattern.compile("^\\| `/(hx-[a-z-]+)[^|]*\\|[^|]*\\S[^|]*\\|[^|]*\\S[^|]*\\|");
        for (String line : Files.readAllLines(Path.of("docs/screens.md"))) {
            row.matcher(line).results().forEach(result -> rows.add(result.group(1)));
        }

        assertThat(rows).containsExactlyElementsOf(registered().keySet());
    }

    @Test
    void theGuideAndTheGameHaveTheSameCommandsAndTheSameAdminOnes() throws IOException {
        Set<String> written = new TreeSet<>();
        Set<String> admins = new TreeSet<>();
        boolean section = false;
        var lines = new java.util.ArrayList<>(Files.readAllLines(Path.of("wiki/Commands.md")));
        // Not published yet; see the page.
        lines.addAll(Files.readAllLines(Path.of("docs/bestiary.md")));
        for (String line : lines) {
            if (line.startsWith("#") || line.startsWith("For admins")) {
                section = line.contains("For admins");
            }
            boolean admin = section || line.contains("| Admins:");
            Pattern.compile("/(hx-[a-z-]+)").matcher(line).results().forEach(result -> {
                written.add(result.group(1));
                if (admin && line.startsWith("| `/")) {
                    admins.add(result.group(1));
                }
            });
        }
        Map<String, String> game = registered();

        assertThat(game.keySet()).containsExactlyElementsOf(written);
        assertThat(game.entrySet().stream()
                        .filter(entry -> !entry.getValue().isEmpty())
                        .map(Map.Entry::getKey))
                .containsExactlyInAnyOrderElementsOf(admins);
        // Encounters and rivals have rights of their own, as the guide says.
        admins.forEach(name -> assertThat(game.get(name))
                .as(name)
                .isEqualTo(
                        name.startsWith("hx-encounter")
                                ? "ENCOUNTERS"
                                : name.startsWith("hx-rival") ? "RIVALS" : "ADMIN"));
    }
}
