package net.ofatech.helixcore.infrastructure.platforms.hytale;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Hytale locks a page on a press until it is answered, so whatever a press throws must still close it. */
class PageHandlerCatchTest {

    @Test
    void everyPageClosesWhateverItsPressThrows() throws IOException {
        List<Path> sources;
        try (Stream<Path> files =
                Files.list(Path.of("src/main/java/net/ofatech/helixcore/infrastructure/platforms/hytale"))) {
            sources = files.toList();
        }
        List<String> handlers = new ArrayList<>();
        for (Path file : sources) {
            String source = Files.readString(file);
            int at = source.indexOf("public void handleDataEvent(");
            if (at < 0) {
                continue;
            }
            int depth = 0;
            int end = source.indexOf('{', at);
            do {
                depth += source.charAt(end) == '{' ? 1 : source.charAt(end) == '}' ? -1 : 0;
                end++;
            } while (depth > 0);
            handlers.add(file.getFileName() + " " + source.substring(at, end));
        }

        assertThat(handlers)
                .hasSizeGreaterThanOrEqualTo(6)
                .allSatisfy(
                        handler -> assertThat(handler).containsPattern("catch \\(Throwable e\\) \\{[^}]*close\\(\\);"));
    }
}
