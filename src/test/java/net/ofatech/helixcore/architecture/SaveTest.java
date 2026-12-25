package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Only ControlCore's Save replaces a file in one step, so a crash mid-write leaves no half file. */
class SaveTest {

    private static final Pattern WRITES =
            Pattern.compile("Files\\s*\\.\\s*(write|writeString|newBufferedWriter|newOutputStream|newByteChannel)\\b"
                    + "|\\b(FileWriter|FileOutputStream|PrintWriter|RandomAccessFile|FileChannel)\\b");

    @Test
    void nothingWritesAFileByItself() throws IOException {
        List<Path> sources;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            sources = files.filter(file -> file.toString().endsWith(".java")).toList();
        }
        assertThat(sources).isNotEmpty();
        for (Path source : sources) {
            assertThat(WRITES.matcher(Files.readString(source)).find())
                    .as("%s writes a file without ControlCore's Save", source)
                    .isFalse();
        }
    }
}
