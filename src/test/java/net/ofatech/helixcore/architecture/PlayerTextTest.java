package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * No new player text is written straight into the code: it goes through {@code Text.key}. The texts from before this
 * rule are counted per file in {@code player-texts.txt}; a count may only go down.
 */
class PlayerTextTest {

    private static final Path ROOT = Path.of("src/main/java/net/ofatech/helixcore");
    private static final Path LEFT = Path.of("src/test/resources/player-texts.txt");

    // Persistence, ports and the public API speak to mod authors and the log; SkinColours and the bestiary's built-ins
    // and the tree and building rules hold the game's own ids beside keyed texts.
    private static final List<String> NOT_FOR_PLAYERS = List.of(
            "infrastructure/persistence",
            "domain/ports",
            "api/",
            "infrastructure/platforms/hytale/SkinColours.java",
            "application/creature/BestiaryBuiltIns.java",
            "application/need/WeaknessesBuiltIns.java",
            "application/ability/AbilitiesBuiltIns.java",
            "domain/model/tribe/TreeKind.java",
            "domain/model/tribe/TreeScan.java",
            "application/tribe/Builder.java",
            "application/tribe/Surveyor.java",
            "domain/model/tribe/Piece.java",
            "infrastructure/platforms/hytale/HytaleBlocks.java");

    private static final Pattern COMMENT = Pattern.compile("(?s)/\\*.*?\\*/|(?m)^\\s*//[^\\n]*$");
    private static final Pattern KEYED =
            Pattern.compile("Text\\.key\\(\\s*\"[^\"]*\",\\s*(?:\"(?:[^\"\\\\]|\\\\.)*\"\\s*\\+?\\s*)+");
    private static final Pattern FOR_THE_LOG = Pattern.compile(
            "[Ee]rrors\\.accept|\\blater\\(|\\blog\\.accept|LOGGER|getLogger\\(\\)|\\.log\\(|warnings?\\.add|problems\\.add|requireNonNull"
                    + "|(?<!Domain)Exception\\(");
    private static final Pattern LITERAL = Pattern.compile("\"((?:[^\"\\\\\\n]|\\\\.)*)\"");
    // Words, a capitalised label, or a piece of a sentence that is put together: not an id, a path or a mark.
    private static final Pattern WORDS = Pattern.compile(
            "[A-Za-z]{2,}[,.:]? [A-Za-z]|^[A-Z][a-z]{2,}[.!?]?$|^(?![A-Za-z]+$)[ ,.(:]*[A-Z]?[a-z]+[ .:,)!?]*$");

    private static Map<String, Integer> written() throws IOException {
        Map<String, Integer> found = new TreeMap<>();
        try (Stream<Path> files = Files.walk(ROOT)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String name = ROOT.relativize(file).toString().replace('\\', '/');
                if (NOT_FOR_PLAYERS.stream().anyMatch(name::startsWith)) {
                    continue;
                }
                String code = COMMENT.matcher(Files.readString(file)).replaceAll("");
                int count = 0;
                for (String statement : code.split("(?<=[;{}])\\s*\\n")) {
                    if (FOR_THE_LOG.matcher(statement).find()) {
                        continue;
                    }
                    Matcher literal = LITERAL.matcher(KEYED.matcher(statement).replaceAll("KEYED("));
                    while (literal.find()) {
                        count += WORDS.matcher(literal.group(1)).find() ? 1 : 0;
                    }
                }
                if (count > 0) {
                    found.put(name, count);
                }
            }
        }
        return found;
    }

    @Test
    void theRivalTextsAreAllTranslatable() throws IOException {
        // The two left in the service are its Health page label and a piece of a log line.
        assertThat(written())
                .containsEntry("application/rival/RivalService.java", 2)
                .doesNotContainKey("application/rival/RivalCommands.java");
    }

    @Test
    void noPlayerTextIsAddedStraightIntoTheCode() throws IOException {
        Map<String, Integer> left = Files.readAllLines(LEFT).stream()
                .map(line -> line.split(" "))
                .collect(Collectors.toMap(
                        part -> part[0], part -> Integer.parseInt(part[1]), (a, b) -> a, TreeMap::new));

        assertThat(written())
                .as("write new player text with Text.key; after translating old text, lower its count in %s", LEFT)
                .isEqualTo(left);
    }
}
