package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import net.ofatech.controlcore.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

/** Every command has a screen: choose it, fill in its arguments, run it. */
class CommandScreenTest {

    private final PlayerId player = PlayerId.of(UUID.randomUUID());
    private final List<List<String>> ran = new ArrayList<>();
    private final List<String> rights = new ArrayList<>(List.of("admin"));
    private final List<String> gated = new ArrayList<>();

    private CommandScreen.Command command(String name, String permission, List<String> required, List<String> options) {
        BiFunction<PlayerId, List<String>, String> handler = (who, values) -> {
            ran.add(values);
            return "Done\nSecond line";
        };
        return new CommandScreen.Command(name, "Does " + name, permission, required, options, handler, (who, work) -> {
            gated.add(name);
            return work;
        });
    }

    private HubSession session() {
        var commands = List.of(
                command("hx-group-kick", null, List.of("player"), List.of("group")),
                command("hx-group", null, List.of(), List.of()),
                command("hx-grant", "admin", List.of("ability"), List.of()));
        return new HubSession(
                player,
                List.of(CommandScreen.tab(
                        () -> commands,
                        (who, right) -> rights.contains(right),
                        (who, command, argument) -> argument.equals("player") ? List.of("Ann", "Bob") : List.of())));
    }

    private static List<String> actions(HubSession.View view) {
        return view.page().cards().stream()
                .map(HubSession.Card::action)
                .filter(action -> !action.isEmpty())
                .toList();
    }

    private static HubSession.View pressed(HubSession session, HubSession.View view) {
        return view.work() == null ? view : session.told(view.work().get());
    }

    @Test
    void topicsLeadToCommandsAndOnlyThoseThePlayerMayRun() {
        HubSession session = session();
        assertThat(actions(session.view())).contains("cmd-topic|group", "cmd-topic|grant");
        assertThat(actions(session.act("cmd-topic|group")))
                .containsExactly("cmd-back", "cmd-open|hx-group", "cmd-open|hx-group-kick");

        rights.clear();
        assertThat(actions(session.act("cmd-back"))).containsExactly("cmd-topic|group");
    }

    @Test
    void aPluralTopicIsNamedInTheSingular() {
        HubSession session = new HubSession(
                player,
                List.of(CommandScreen.tab(
                        () -> List.of(command("hx-abilities", null, List.of(), List.of())),
                        (who, right) -> true,
                        (who, command, argument) -> List.of())));

        assertThat(actions(session.view())).containsExactly("cmd-topic|ability");
    }

    @Test
    void pickedAndTypedValuesReachTheHandlerInOrderThroughItsGate() {
        HubSession session = session();
        session.act("cmd-topic|group");
        assertThat(actions(session.act("cmd-open|hx-group-kick")))
                .contains("cmd-pick|0|Ann", "cmd-pick|0|Bob", "cmd-set|0", "cmd-set|1", "cmd-run");
        session.act("cmd-pick|0|Bob");
        session.act("cmd-set|1", " Wolves ");

        HubSession.View after = pressed(session, session.act("cmd-run"));

        assertThat(ran).containsExactly(List.of("Bob", "Wolves"));
        assertThat(gated).containsExactly("hx-group-kick");
        assertThat(after.page().cards()).extracting(HubSession.Card::body).contains("Done", "Second line");

        // A second press hands over the same values, so a command that asks twice can be confirmed.
        pressed(session, session.act("cmd-run"));
        assertThat(ran).hasSize(2).containsOnly(List.of("Bob", "Wolves"));
    }

    @Test
    void anUnfilledArgumentRunsNothingAndAnOptionMayStayEmpty() {
        HubSession session = session();
        session.act("cmd-topic|group");
        session.act("cmd-open|hx-group-kick");

        assertThat(pressed(session, session.act("cmd-run")).notice()).contains("player");
        assertThat(ran).isEmpty();

        session.act("cmd-set|0", "Ann");
        pressed(session, session.act("cmd-run"));
        assertThat(ran).containsExactly(List.of("Ann", ""));
    }

    @Test
    void theRightIsAskedAgainOnThePressAndWhereTheWorkRuns() {
        HubSession session = session();
        session.act("cmd-topic|grant");
        session.act("cmd-open|hx-grant");
        session.act("cmd-set|0", "fly");
        HubSession.View waiting = session.act("cmd-run");

        rights.clear();
        pressed(session, waiting);
        assertThat(ran).isEmpty();
        assertThat(actions(session.act("cmd-run"))).doesNotContain("cmd-run");
        assertThat(ran).isEmpty();
    }
}
