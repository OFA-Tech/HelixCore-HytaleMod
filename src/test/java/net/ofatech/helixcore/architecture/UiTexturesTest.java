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

class UiTexturesTest {

    // Windows finds a file whatever its capitals; the game's asset list does not have to.
    @Test
    void everyPictureAPageNamesIsThereSpelledTheSameWay() throws IOException {
        Path root = Path.of("src/main/resources/Common/UI/Custom/Pages/HelixCore");
        Pattern named = Pattern.compile("\"([\\w./-]+)\\.png\"");
        List<String> missing = new ArrayList<>();
        try (var files = Files.walk(root)) {
            List<Path> all = files.toList();
            List<String> there =
                    all.stream().map(path -> path.toString().replace('\\', '/')).toList();
            for (Path page : all) {
                if (!page.toString().endsWith(".ui")) {
                    continue;
                }
                Matcher matcher = named.matcher(Files.readString(page));
                while (matcher.find()) {
                    String file = page.resolveSibling(matcher.group(1))
                            .normalize()
                            .toString()
                            .replace('\\', '/');
                    if (!there.contains(file + ".png") && !there.contains(file + "@2x.png")) {
                        missing.add(page + " names " + matcher.group(1) + ".png");
                    }
                }
            }
        }
        assertThat(missing).isEmpty();
    }
}
