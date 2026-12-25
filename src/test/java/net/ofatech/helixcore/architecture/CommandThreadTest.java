package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** A command runs on a world thread unless it is registered as slow. */
class CommandThreadTest {

    // What saves a summon's file or waits for a world.
    private static final Pattern SLOW =
            Pattern.compile("summons\\.(call|captureRecent|give|name|rename|release|sendAway|resetName)\\(|names\\.");
    private static final Pattern REGISTRATION =
            Pattern.compile("(?m)^\\s*(command|slowCommand|diplomacyCommand)\\($|getCommandRegistry\\(\\)");

    @Test
    void commandsThatSaveOrWaitForAWorldLeaveTheGameThread() throws IOException {
        String main = Files.readString(Path.of("src/main/java/net/ofatech/helixcore/Main.java"))
                .replace("\r\n", "\n");
        var found = REGISTRATION.matcher(main).results().toList();
        List<String> onTheGameThread = new ArrayList<>();
        List<String> slow = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            int end = i + 1 < found.size() ? found.get(i + 1).start() : main.length();
            // Up to the end of the registration's statement.
            String block = main.substring(found.get(i).start(), end);
            block = block.substring(0, block.contains(");\n") ? lastOfStatement(block) : block.length());
            var name = Pattern.compile("\"(hx-[a-z-]+)\"").matcher(block);
            if (!name.find() || !SLOW.matcher(block).find()) {
                continue;
            }
            ("slowCommand".equals(found.get(i).group(1)) ? slow : onTheGameThread).add(name.group(1));
        }

        assertThat(onTheGameThread).isEmpty();
        assertThat(slow).contains("hx-summon", "hx-capture", "hx-summon-give", "hx-summon-name");
    }

    // A registration ends where its brackets close.
    private static int lastOfStatement(String block) {
        int open = 0;
        boolean quoted = false;
        for (int i = block.indexOf('('); i < block.length(); i++) {
            char c = block.charAt(i);
            if (c == '"' && block.charAt(i - 1) != '\\') {
                quoted = !quoted;
            } else if (!quoted && c == '(') {
                open++;
            } else if (!quoted && c == ')' && --open == 0) {
                return i + 1;
            }
        }
        return block.length();
    }
}
