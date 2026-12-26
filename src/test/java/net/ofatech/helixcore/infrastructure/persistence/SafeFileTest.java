package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A file that could not be read is copied aside, and no copy is ever written over. */
class SafeFileTest {

    @TempDir
    Path folder;

    private final Exception problem = new IOException("bad");

    @Test
    void eachDifferentBrokenFileGetsTheNextNumberAndTheSameOneIsNotCopiedAgain() throws IOException {
        Path file = folder.resolve("groups.json");

        assertThat(kept(file, "first")).isEqualTo(folder.resolve("groups.json.broken"));
        assertThat(kept(file, "second")).isEqualTo(folder.resolve("groups.json.broken-2"));
        assertThat(kept(file, "third")).isEqualTo(folder.resolve("groups.json.broken-3"));
        assertThat(kept(file, "second")).isEqualTo(folder.resolve("groups.json.broken-2"));

        assertThat(folder.resolve("groups.json.broken")).hasContent("first");
        assertThat(folder.resolve("groups.json.broken-2")).hasContent("second");
        assertThat(folder.resolve("groups.json.broken-3")).hasContent("third");
        assertThat(folder.resolve("groups.json.broken-4")).doesNotExist();
        assertThat(file).hasContent("second");
    }

    @Test
    void aCopyThatCannotBeMadeIsSaidAndTheProblemKeepsWhy() {
        Path gone = folder.resolve("gone.json");

        assertThat(SafeFile.keepBroken(gone, problem)).isEmpty();
        assertThat(problem.getSuppressed()).hasSize(1);
    }

    private Path kept(Path file, String content) throws IOException {
        Files.writeString(file, content);
        return SafeFile.keepBroken(file, problem).orElseThrow();
    }
}
