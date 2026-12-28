package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class SavedGsonTest {

    // A Gson of its own cannot handle an Instant on a real server.
    @Test
    void everyStoreUsesTheSharedGson() throws IOException {
        Path stores = Path.of("src/main/java/net/ofatech/helixcore/infrastructure/persistence");
        try (Stream<Path> files = Files.list(stores)) {
            List<String> own = files.filter(file -> !file.endsWith("SavedJson.java"))
                    .filter(file -> read(file).matches("(?s).*new Gson(Builder)?\\(.*"))
                    .map(file -> file.getFileName().toString())
                    .toList();
            assertThat(own).isEmpty();
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
