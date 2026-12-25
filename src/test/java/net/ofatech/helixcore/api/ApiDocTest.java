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
        String kits = guide.substring(guide.indexOf("\n## Kits"));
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
                String accessor = "api." + Character.toLowerCase(type.charAt(0))
                        + type.substring(1).replace("Api", "") + "()";
                boolean found = file.getParent().endsWith("kit")
                        ? kits.contains(type)
                        : headings.stream().anyMatch(line -> line.contains(accessor) || line.contains(type));
                if (!found) {
                    missing.add(type);
                }
            }
        }

        assertThat(missing).isEmpty();
    }

    @Test
    void theGuideHoldsEveryExampleWordForWord() throws IOException {
        String guide = read(Path.of("docs/api.md"));
        var examples = Pattern.compile("// example: (\\w+)\n(.*?)\n *// end", Pattern.DOTALL)
                .matcher(read(Path.of("src/test/java/net/ofatech/helixcore/api/ApiExamples.java")));
        List<String> missing = new ArrayList<>();
        int count = 0;
        while (examples.find()) {
            count++;
            String block = "```java\n" + examples.group(2).stripIndent() + "\n```";
            int heading = guide.indexOf("(`api." + examples.group(1) + "()`)\n");
            int next = guide.indexOf("\n## ", heading + 1);
            if (heading < 0
                    || !guide.substring(heading, next < 0 ? guide.length() : next)
                            .contains(block)) {
                missing.add(examples.group(1));
            }
        }

        assertThat(count).isEqualTo(exampleMethods().size());
        assertThat(missing).isEmpty();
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
                .filter(method -> Modifier.isStatic(method.getModifiers()) && !method.isSynthetic())
                .toList();
    }

    // An API that takes anything and answers nothing: the examples are about what they build and call.
    private static Object stub(Class<?> type) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> result = method.getReturnType();
            if (result.getName().endsWith("Api")) {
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
