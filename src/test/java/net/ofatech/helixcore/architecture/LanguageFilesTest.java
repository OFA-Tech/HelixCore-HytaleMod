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
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Every translation key in the code has a text in English, Portuguese and Spanish. */
class LanguageFilesTest {

    private static final Pattern KEY =
            Pattern.compile("Text\\.key\\(\\s*\"helixcore\\.([a-z_.]+)\",\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    private static final List<String> SAME_WORD = List.of(
            "Gene",
            "{n} min",
            "{n} s",
            "General",
            "Combo",
            "Trork",
            "Goblin",
            "{xp} xp",
            "{why}.",
            "{name}: {why}.",
            "{name}: {order}.",
            "{name}: {state} - {abilities}");

    private static Map<String, String> used() throws IOException {
        Map<String, String> used = new TreeMap<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Matcher found = KEY.matcher(Files.readString(file));
                while (found.find()) {
                    String before = used.put(found.group(1), found.group(2));
                    assertThat(before == null || before.equals(found.group(2)))
                            .as("one English text for %s", found.group(1))
                            .isTrue();
                }
            }
        }
        return used;
    }

    private static Map<String, String> file(String language) throws IOException {
        Map<String, String> texts = new TreeMap<>();
        for (String line :
                Files.readAllLines(Path.of("src/main/resources/Server/Languages", language, "helixcore.lang"))) {
            if (!line.isBlank()) {
                String[] parts = line.split(" = ", 2);
                texts.put(parts[0], parts[1]);
            }
        }
        return texts;
    }

    private static List<String> placeholders(String text) {
        return Pattern.compile("\\{[a-z_]+}")
                .matcher(text)
                .results()
                .map(found -> found.group())
                .sorted()
                .toList();
    }

    @Test
    void noTextWasSavedThroughTheWrongEncoding() throws IOException {
        // UTF-8 read as Windows-1252 leaves a lead letter followed by what a second byte becomes there.
        byte[] second = new byte[64];
        for (int index = 0; index < second.length; index++) {
            second[index] = (byte) (0x80 + index);
        }
        String after = new String(second, java.nio.charset.Charset.forName("windows-1252"));
        Pattern broken = Pattern.compile("[\\u00c2\\u00c3][" + Pattern.quote(after) + "]|\\u00e2\\u20ac|\\ufffd");
        for (String language : new String[] {"en-US", "pt-BR", "es-ES"}) {
            assertThat(file(language).values())
                    .as(language)
                    .noneMatch(text -> broken.matcher(text).find());
        }
    }

    @Test
    void everyGroupAndFactionRefusalHasATranslationKey() throws IOException {
        Pattern plain = Pattern.compile(
                "Error\\.\\w+\\(\\s*\"((?:Group|Faction|Summon|Individual)\\.\\w+)\",(?!\\s*Text\\.key)");
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                assertThat(plain.matcher(Files.readString(file)).results().map(found -> found.group(1)))
                        .as(file.getFileName().toString())
                        .isEmpty();
            }
        }
    }

    @Test
    void noTextTellsThePlayerToTypeACommand() throws IOException {
        for (String language : new String[] {"en-US", "pt-BR", "es-ES"}) {
            var file = java.nio.file.Path.of("src/main/resources/Server/Languages", language, "helixcore.lang");
            assertThat(java.nio.file.Files.readAllLines(file))
                    .filteredOn(line -> line.contains("/hx-"))
                    .isEmpty();
        }
    }

    // The HUD cuts a longer text to "...". "Slot 6" is what was seen to fit the key tag; the pill under a slot is
    // about twice as wide as the tag, taken as 12 characters. Character counts stand in for widths.
    @Test
    void theSlotHudTextsFitTheirBoxes() throws IOException {
        Map<String, Integer> room = Map.of(
                "command.slot_name", 6,
                "slots.empty", 12,
                "slots.locked", 12,
                "slots.charge", 12,
                "wheel.on", 12);
        for (String language : List.of("en-US", "pt-BR", "es-ES")) {
            Map<String, String> texts = file(language);
            room.forEach((key, most) -> assertThat(
                            texts.get(key).replace("{slot}", "6").replace("{seconds}", "999"))
                    .as("%s %s", language, key)
                    .hasSizeLessThanOrEqualTo(most));
        }
    }

    @Test
    void everyKeyIsInAllThreeLanguagesAndTheEnglishMatchesTheCode() throws IOException {
        Map<String, String> used = used();

        assertThat(used).isNotEmpty();
        assertThat(file("en-US")).isEqualTo(used);
        for (String language : List.of("pt-BR", "es-ES")) {
            assertThat(file(language).keySet()).as(language).isEqualTo(used.keySet());
            // An English line left in place is a forgotten translation, unless the language has the same word.
            assertThat(file(language).values())
                    .as(language)
                    .noneMatch(text -> used.containsValue(text) && !SAME_WORD.contains(text));
            Map<String, String> texts = file(language);
            used.forEach((key, english) -> assertThat(placeholders(texts.get(key)))
                    .as("%s %s", language, key)
                    .isEqualTo(placeholders(english)));
        }
    }
}
