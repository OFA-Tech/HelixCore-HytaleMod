package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Which permission node guards what, read from the source: the places that ask need the game to run. What each place
 * does with a "no" is tested with the classes themselves.
 */
class PermissionNodeTest {

    private static final String ROOT = "src/main/java/net/ofatech/helixcore/";

    // Without line breaks and indents, so that formatting does not matter.
    private static String source(String file) throws IOException {
        return Files.readString(Path.of(file)).replaceAll("\\s+", " ").replace("( ", "(");
    }

    private static String asks(String node) {
        return "controlCore.permissions().has(\\w+, " + node + ")";
    }

    @Test
    void theNodesInTheCodeAreTheOnesServerOwnersAreTold() throws IOException {
        var node = Pattern.compile("\"(ofatech\\.helixcore\\.[a-z.]+)\"");
        var code = node.matcher(source(ROOT + "Main.java") + source(ROOT + "application/runtime/HelixCommands.java"))
                .results()
                .map(found -> found.group(1))
                .distinct();
        var told = Pattern.compile("(?m)^\\| `(ofatech\\.helixcore\\.[a-z.]+)`")
                .matcher(Files.readString(Path.of("wiki/Installing.md")))
                .results()
                .map(found -> found.group(1));

        assertThat(code.toList())
                .containsExactlyInAnyOrderElementsOf(told.toList())
                .containsExactlyInAnyOrder(
                        "ofatech.helixcore.admin",
                        "ofatech.helixcore.flight.break",
                        "ofatech.helixcore.construct",
                        "ofatech.helixcore.encounters",
                        "ofatech.helixcore.rivals");
    }

    @Test
    void eachNodeGuardsItsOwnPart() throws IOException {
        String main = source(ROOT + "Main.java");

        assertThat(main)
                .containsPattern("new HytaleMovement\\(player -> " + quoted(asks("FLIGHT_BREAKS_BLOCKS")))
                .containsPattern("WorldActions\\(player -> " + quoted(asks("CONSTRUCTS")))
                .containsPattern("mayRun = admin -> " + quoted(asks("ENCOUNTERS")))
                .contains(
                        "if (mayRun.test(player)) { tabs.add(HubTabs.encounters(encounters, encounterCommands, mayRun));")
                .containsPattern("mayEnd = admin -> " + quoted(asks("RIVALS")))
                .contains("if (mayEnd.test(player)) { tabs.add(HubTabs.rivalAdmin(rivals, rivalCommands, mayEnd));")
                .containsPattern("isAdmin = admin -> " + quoted(asks("HelixCommands.ADMIN")))
                .containsPattern(
                        "if \\(isAdmin.test\\(player\\)\\) \\{ tabs.add\\(HubTabs.camps\\(HubTabs.namedAdmin\\("
                                + "HubTabs.groupAdmin\\([^;]*isAdmin\\), [^;]*isAdmin\\), campScreen, isAdmin\\)\\);");
    }

    @Test
    void flightBreaksNothingWithoutItsNode() throws IOException {
        String movement = source(ROOT + "infrastructure/platforms/hytale/HytaleMovement.java");
        String breaking = movement.substring(movement.indexOf("private void breakAhead("));

        assertThat(breaking)
                .containsSubsequence(
                        "if (!mayBreakBlocks.test(PlayerId.of(player.getUuid()))) { return; }", "performBlockBreak(");
        assertThat(movement.split("performBlockBreak\\(", -1)).hasSize(2);
    }

    // The call with its brackets and dots taken literally; \w+ stays the name of whoever is asked about.
    private static String quoted(String call) {
        return call.replace(".", "\\.").replace("(", "\\(").replace(")", "\\)");
    }
}
