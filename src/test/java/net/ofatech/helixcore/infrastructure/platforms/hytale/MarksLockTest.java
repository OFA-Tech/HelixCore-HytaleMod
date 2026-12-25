package net.ofatech.helixcore.infrastructure.platforms.hytale;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The marks are shared by every world, so only the marks themselves are touched under their lock. */
class MarksLockTest {

    @Test
    void nothingThatCanBeSlowRunsUnderTheMarksLock() throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/net/ofatech/helixcore/infrastructure/platforms/hytale/HytaleActions.java"));
        List<String> locked = new ArrayList<>();
        for (int at = source.indexOf("synchronized (marks) {");
                at >= 0;
                at = source.indexOf("synchronized (marks) {", at + 1)) {
            int depth = 0;
            int end = source.indexOf('{', at);
            do {
                depth += source.charAt(end) == '{' ? 1 : source.charAt(end) == '}' ? -1 : 0;
                end++;
            } while (depth > 0);
            locked.add(source.substring(at, end));
        }

        assertThat(locked)
                .isNotEmpty()
                .allSatisfy(block -> assertThat(block)
                        .doesNotContain("targets(", "executeDamage", "statuses.", "reacted.")
                        .doesNotContainPattern("(?<!met\\.add\\(\\(\\) -> )happen\\("));
    }
}
