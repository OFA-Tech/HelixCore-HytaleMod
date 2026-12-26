package net.ofatech.helixcore.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

/** docs/api.md has a section for every public API type, and its examples are the ones in {@link ApiExamples}. */
class ApiDocTest {

    private static final Path API = Path.of("src/main/java/net/ofatech/helixcore/api");

    private static String read(Path file) throws IOException {
        return Files.readString(file).replace("\r\n", "\n");
    }

    @Test
    void everyPublicApiTypeHasASection() throws IOException {
        String guide = read(Path.of("docs/api.md"));
        List<String> headings =
                guide.lines().filter(line -> line.startsWith("## ")).toList();
        List<String> missing = new ArrayList<>();
        try (Stream<Path> files = Files.walk(API)) {
            for (Path file : files.filter(path -> path.toString().endsWith("Api.java")
                            || path.getParent().endsWith("kit")
                                    && path.toString().endsWith(".java"))
                    .toList()) {
                String type = file.getFileName().toString().replace(".java", "");
                if (type.equals("HelixCoreApi") || type.equals("package-info")) {
                    continue;
                }
                // A type's own heading ends with its accessor: being named in another type's heading is not one.
                String own = "(`api." + Character.toLowerCase(type.charAt(0))
                        + type.substring(1).replace("Api", "") + "()`)";
                boolean found = file.getParent().endsWith("kit")
                        ? javaBlocks(guide).stream().anyMatch(block -> block.contains(type))
                        : headings.stream().anyMatch(line -> line.endsWith(own));
                if (!found) {
                    missing.add(type);
                }
            }
        }

        assertThat(missing).isEmpty();
    }

    @Test
    void everyJavaBlockOfTheGuideIsACompiledExample() throws IOException {
        var examples = Pattern.compile("// example: (\\w+)\n(.*?)\n *// end", Pattern.DOTALL)
                .matcher(read(Path.of("src/test/java/net/ofatech/helixcore/api/ApiExamples.java")));
        List<String> written = new ArrayList<>();
        while (examples.find()) {
            written.add(examples.group(2).stripIndent());
        }

        assertThat(written).hasSize(exampleMethods().size());
        assertThat(javaBlocks(read(Path.of("docs/api.md")))).containsExactlyInAnyOrderElementsOf(written);
    }

    private static List<String> javaBlocks(String guide) {
        return Pattern.compile("^```java\n(.*?)\n```$", Pattern.DOTALL | Pattern.MULTILINE)
                .matcher(guide)
                .results()
                .map(block -> block.group(1))
                .toList();
    }

    @Test
    void everyExampleBuildsWhatItRegisters() throws ReflectiveOperationException {
        var api = (HelixCoreApi) stub(HelixCoreApi.class);
        for (Method example : exampleMethods()) {
            Object[] given = Stream.of(example.getParameterTypes())
                    .map(type -> type == HelixCoreApi.class
                            ? api
                            : type == UUID.class ? UUID.randomUUID() : PlayerId.of(UUID.randomUUID()))
                    .toArray();
            example.invoke(null, given);
        }
    }

    private static List<Method> exampleMethods() {
        return Stream.of(ApiExamples.class.getDeclaredMethods())
                .filter(method -> Modifier.isStatic(method.getModifiers())
                        && !method.isSynthetic()
                        && !Modifier.isPrivate(method.getModifiers()))
                .toList();
    }

    // An API that takes anything and answers nothing: the examples are about what they build and call.
    private static Object stub(Class<?> type) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> result = method.getReturnType();
            if (result.getName().endsWith("Api") || result == net.ofatech.controlcore.api.Setting.class) {
                return stub(result);
            }
            if (result == boolean.class) {
                return false;
            }
            if (result == long.class) {
                return 0L;
            }
            if (result == double.class) {
                return 0.0;
            }
            if (result == int.class) {
                return 0;
            }
            return result == List.class ? List.of() : null;
        });
    }
}
