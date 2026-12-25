package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.EncountersApi.Running;
import net.ofatech.helixcore.application.hud.HubSession;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.Places;
import org.junit.jupiter.api.Test;

/** The encounter commands and the hub's Encounters tab. */
class EncounterCommandsTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId NOWHERE = PlayerId.of(new UUID(0, 2));
    private static final Home.Spot HERE = new Home.Spot("default", 10.7, 64, -3.2);

    private boolean allowed = true;
    private final List<String> told = new ArrayList<>();
    private final FakeEncounters encounters = new FakeEncounters();
    private final EncounterCommands commands = new EncounterCommands(
            encounters,
            new Places() {
                @Override
                public Optional<Home.Spot> where(PlayerId player) {
                    return player.equals(ANA) ? Optional.of(HERE) : Optional.empty();
                }

                @Override
                public void move(PlayerId player, Home.Spot to) {}
            },
            (player, text) -> told.add(text));
    private final HubSession.Tab tab = HubTabs.encounters(encounters, commands, player -> allowed);

    @Test
    void theListNumbersWhatRuns() {
        assertThat(commands.list(ANA)).isEqualTo("Installed: Arena, Den\nNone is running.");

        commands.start(ANA, "Den");
        assertThat(commands.list(ANA)).isEqualTo("Installed: Arena, Den\n1. Den in default at 10, 64, -4");
    }

    @Test
    void startingPutsItWhereTheAdminStands() {
        assertThat(commands.start(ANA, "Den")).isEqualTo("Started Den here.");
        assertThat(encounters.runs).extracting(Running::at).containsExactly(HERE);
    }

    @Test
    void aStartThatFailsSaysWhy() {
        assertThat(commands.start(ANA, "Nope")).isEqualTo("There is no encounter Nope. See the Encounters tab.");
        assertThat(commands.start(NOWHERE, "Den")).isEqualTo("You are not in a world.");
        assertThat(encounters.runs).isEmpty();
    }

    @Test
    void stoppingEndsTheOneThatWasShown() {
        commands.start(ANA, "Den");
        commands.start(ANA, "Arena");
        commands.list(ANA);
        encounters.stop(encounters.runs.get(0).run());

        assertThat(commands.stop(ANA, "1")).isEqualTo("Den is no longer running.");
        assertThat(encounters.runs).hasSize(1);
        assertThat(commands.stop(ANA, "2")).isEqualTo("Stopped Arena.");
        assertThat(encounters.runs).isEmpty();
    }

    @Test
    void aStartTheWorldHasNotAnsweredYetIsNotCalledAFailure() {
        encounters.world = new CompletableFuture<>();

        assertThat(commands.start(ANA, "Den")).isEqualTo("Asked default to start Den. The answer comes in chat.");
        assertThat(told).isEmpty();

        encounters.world.complete(null);
        assertThat(told).containsExactly("Started Den here.");
        assertThat(encounters.runs).hasSize(1);
    }

    @Test
    void aStopTheWorldHasNotAnsweredYetIsNotCalledDone() {
        commands.start(ANA, "Den");
        commands.list(ANA);
        encounters.world = new CompletableFuture<>();

        assertThat(commands.stop(ANA, "1")).isEqualTo("Asked default to stop Den. The answer comes in chat.");
        encounters.world.complete(null);
        assertThat(told).containsExactly("Stopped Den.");
    }

    @Test
    void anAnswerThatIsThereAtOnceIsNotRepeatedInChat() {
        assertThat(commands.start(ANA, "Den")).isEqualTo("Started Den here.");
        assertThat(told).isEmpty();
    }

    @Test
    void aNumberThatWasNotShownStopsNothing() {
        commands.start(ANA, "Den");
        for (String number : List.of("1", "0", "x")) {
            assertThat(commands.stop(ANA, number))
                    .isEqualTo(
                            "There is no encounter " + number + " in the list you were shown. Look at the list again.");
        }
        assertThat(encounters.runs).hasSize(1);
    }

    @Test
    void theTabStartsAndStops() {
        HubSession hub = new HubSession(ANA, List.of(tab));

        assertThat(hub.act("start|Den").notice()).isEqualTo("Started Den here.");
        String stop = "stop|" + encounters.runs.get(0).run();
        assertThat(hub.act(stop).notice()).isEqualTo("Press Stop again to confirm.");
        assertThat(hub.act(stop).notice()).isEqualTo("Stopped Den.");
        assertThat(encounters.runs).isEmpty();
    }

    @Test
    void aTabLeftOpenDoesNothingOnceTheRightIsGone() {
        assertThat(tab.page(ANA).cards()).hasSize(2);
        allowed = false;

        assertThat(tab.page(ANA).cards()).isEmpty();
        assertThat(tab.act(ANA, "start|Den")).isEqualTo("You may not do that.");
        assertThat(encounters.runs).isEmpty();
    }
}
