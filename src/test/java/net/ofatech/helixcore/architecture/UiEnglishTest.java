package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class UiEnglishTest {

    // Words written in a layout stay English for everyone unless the code puts the player's own words there.
    @Test
    void everyWordWrittenInALayoutIsReplacedByTheCode() throws IOException {
        StringBuilder code = new StringBuilder();
        try (var files = Files.walk(Path.of("src/main/java"))) {
            for (Path file :
                    files.filter(path -> path.toString().endsWith(".java")).toList()) {
                code.append(Files.readString(file));
            }
        }
        Pattern element = Pattern.compile("(#\\w+)?\\s*\\{[^{}]*?\\bText: \"([^\"]*\\p{L}{2}[^\"]*)\"");
        List<String> english = new ArrayList<>();
        try (var files = Files.walk(Path.of("src/main/resources/Common/UI/Custom/Pages/HelixCore"))) {
            for (Path page :
                    files.filter(path -> path.toString().endsWith(".ui")).toList()) {
                Matcher matcher = element.matcher(Files.readString(page));
                while (matcher.find()) {
                    String id = matcher.group(1);
                    // A numbered button is named in the code as its stem plus the number.
                    if (id == null
                            || !code.toString().contains(id + ".Text")
                                    && !code.toString().contains(id.replaceAll("\\d+$", "") + "\" + ")) {
                        english.add(page.getFileName() + " " + id + " \"" + matcher.group(2) + "\"");
                    }
                }
            }
        }
        assertThat(english.stream().distinct().sorted().toList()).isEmpty();
    }
}
