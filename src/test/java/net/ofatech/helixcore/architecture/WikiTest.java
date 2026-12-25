package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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

    // Remove after the patent lawyer's review of personal rivals, creature memory and named creatures. Group rivalry is
    // not held.
    @Test
    void publishedTextDoesNotNameTheHeldFeatures() throws IOException {
        Pattern held = Pattern.compile("(?im)hx-rival|hx-creatures-forget|neverRivals|rivals\\(\\)|rivals\\.json"
                + "|helixcore\\.rivals|your rival|rivals may hunt|personal rival|rival reward|\\*\\*Rivals\\*\\*"
                + "|^## Rivals|Rivals, Encounters|Rivals are |creatures?[ -]that[ -]remember|remembers? of players"
                + "|players it remembers|level and memory|`memory`|memory\\(\\)|MemoryApi|`regard`"
                + "|hx-named|hx-summon-name|hx-adopt|named summon|summon names?\\b|a name needs|summon a name|resetName"
                + "|\\badopted\\b|individuals\\(\\)|individuals/|(?-i:`CREATURES`)|group's creatures|tie creatures");
        List<Path> published = new ArrayList<>(files(WIKI, ".md"));
        published.addAll(List.of(Path.of("README.md"), Path.of("CHANGELOG.md"), Path.of("docs", "curseforge.md")));
        for (Path page : published) {
            assertThat(held.matcher(Files.readString(page)).results().map(found -> found.group()))
                    .as(page.toString())
                    .isEmpty();
        }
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
        // Held features stay out of the published wiki until a lawyer has looked, so their commands are in docs/.
        String page = Files.readString(WIKI.resolve("Commands.md"))
                + Files.readString(Path.of("docs", "rivals.md"))
                + Files.readString(Path.of("docs", "creature-memory.md"))
                + Files.readString(Path.of("docs", "named-creatures.md"));
        Set<String> commands = new TreeSet<>();
        for (Path source : files(Path.of("src/main/java"), ".java")) {
            commands.addAll(found(COMMAND, Files.readString(source)));
        }
        assertThat(commands).as("commands found in the code").hasSizeGreaterThan(40);
        for (String command : commands) {
            assertThat(Pattern.compile("`/" + command + "[ `]").matcher(page).find())
                    .as("/%s is on wiki/Commands.md or a held page in docs/", command)
                    .isTrue();
        }
    }
}
