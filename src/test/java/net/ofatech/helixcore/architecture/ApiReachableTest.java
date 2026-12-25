package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.ofatech.helixcore.api.HelixCoreApi;
import org.junit.jupiter.api.Test;

/** A feature is not finished until other mods can use it: every *Api is handed out by HelixCoreApi. */
class ApiReachableTest {

    /** The interfaces no mod reaches from HelixCoreApi, each with why. */
    private static final Map<String, String> NOT_HANDED_OUT = Map.of("HelixCoreApi", "it is the way in");

    @Test
    void everyApiInterfaceCanBeReachedFromHelixCoreApi() throws IOException {
        Set<String> reached = new TreeSet<>();
        var next = new ArrayDeque<Class<?>>(List.of(HelixCoreApi.class));
        while (!next.isEmpty()) {
            Arrays.stream(next.remove().getMethods())
                    .map(method -> method.getReturnType())
                    .filter(type -> type.getSimpleName().endsWith("Api") && reached.add(type.getSimpleName()))
                    .forEach(next::add);
        }
        reached.addAll(NOT_HANDED_OUT.keySet());
        try (Stream<Path> files = Files.list(Path.of("src/main/java/net/ofatech/helixcore/api"))) {
            List<String> written = files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith("Api.java"))
                    .map(name -> name.replace(".java", ""))
                    .toList();

            assertThat(reached).containsAll(written);
        }
    }
}
