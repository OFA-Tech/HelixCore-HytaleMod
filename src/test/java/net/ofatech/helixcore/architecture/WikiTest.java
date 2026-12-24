package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Keeps the published wiki (the {@code wiki/} folder) whole and in step with the commands in the code. */
class WikiTest {

    private static final Path WIKI = Path.of("wiki");
    /** A link to another wiki page: a bare page name, optionally with an anchor. */
    private static final Pattern PAGE_LINK = Pattern.compile("[]][(]([A-Za-z0-9-]+)(#[^)]*)?[)]");

    private static final Pattern COMMAND = Pattern.compile("\"(hx-[a-z-]+)\"");

    private static List<Path> files(Path folder, String ending) throws IOException {
        try (Stream<Path> all = Files.walk(folder)) {
            return all.filter(file -> file.toString().endsWith(ending)).toList();
        }
    }

    private static Set<String> found(Pattern pattern, String text) {
        Set<String> all = new TreeSet<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            all.add(matcher.group(1));
        }
        return all;
    }

    @Test
    void everyLinkLeadsToAPage() throws IOException {
        for (Path page : files(WIKI, ".md")) {
            for (String target : found(PAGE_LINK, Files.readString(page))) {
                assertThat(WIKI.resolve(target + ".md"))
                        .as("%s links to %s", page.getFileName(), target)
                        .exists();
            }
        }
    }

    @Test
    void everyPageIsInTheSidebar() throws IOException {
        Set<String> listed = found(PAGE_LINK, Files.readString(WIKI.resolve("_Sidebar.md")));
        for (Path page : files(WIKI, ".md")) {
            String name = page.getFileName().toString().replace(".md", "");
            if (!name.startsWith("_")) {
                assertThat(listed).as("the sidebar").contains(name);
            }
        }
    }

    @Test
    void everyCommandIsOnTheCommandsPage() throws IOException {
        // Rivals stay out of the published wiki until a lawyer has looked at them, so their commands are in docs/.
        String page = Files.readString(WIKI.resolve("Commands.md")) + Files.readString(Path.of("docs", "rivals.md"));
        Set<String> commands = new TreeSet<>();
        for (Path source : files(Path.of("src/main/java"), ".java")) {
            commands.addAll(found(COMMAND, Files.readString(source)));
        }
        assertThat(commands).as("commands found in the code").hasSizeGreaterThan(40);
        for (String command : commands) {
            assertThat(Pattern.compile("`/" + command + "[ `]").matcher(page).find())
                    .as("/%s is on wiki/Commands.md or docs/rivals.md", command)
                    .isTrue();
        }
    }
}
