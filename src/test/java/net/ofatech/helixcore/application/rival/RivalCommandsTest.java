package net.ofatech.helixcore.application.rival;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.RivalsApi;
import net.ofatech.helixcore.application.hud.HubSession;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.RivalKind;
import org.junit.jupiter.api.Test;

/** The rival commands, and the hub's tabs for players and for admins. */
class RivalCommandsTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));

    private boolean allowed = true;
    private final Fake rivals = new Fake();
    private final RivalCommands commands =
            new RivalCommands(rivals, player -> player.equals(ANA.value()) ? "Ana" : "Bo");
    private final HubSession.Tab own = HubTabs.rivals(rivals);
    private final HubSession.Tab admin = HubTabs.rivalAdmin(rivals, commands, player -> allowed);

    private static final class Fake implements RivalsApi {
        final List<Rival> known = new ArrayList<>(List.of(
                Rival.made(new UUID(1, 1), ANA, "Example_Role", "Grak", 7, NOW),
                Rival.made(new UUID(1, 2), BO, "Example_Role", "Morn", 9, NOW)));
        final Set<PlayerId> refusing = new HashSet<>();
        boolean saving = true;

        @Override
        public Subscription register(String modId, int priority, String role, RivalKind kind) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Subscription exclude(String role) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Rival> all() {
            return List.copyOf(known);
        }

        @Override
        public List<Rival> of(PlayerId player) {
            return known.stream().filter(rival -> rival.player().equals(player)).toList();
        }

        @Override
        public String title(Rival rival) {
            return rival.name() + " the Tested";
        }

        @Override
        public CompletableFuture<Boolean> make(PlayerId creature, PlayerId player) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean send(UUID id) {
            for (Rival rival : known) {
                if (rival.id().equals(id) && rival.state() instanceof Rival.State.Away) {
                    known.set(known.indexOf(rival), rival.coming(NOW));
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean end(UUID id) {
            return saving && known.removeIf(rival -> rival.id().equals(id));
        }

        @Override
        public void forget(PlayerId player) {
            of(player).forEach(rival -> end(rival.id()));
        }

        @Override
        public boolean refused(PlayerId player) {
            return refusing.contains(player);
        }

        @Override
        public void refuse(PlayerId player, boolean refused) {
            if (refused) {
                refusing.add(player);
            } else {
                refusing.remove(player);
            }
        }

        @Override
        public void onChange(Consumer<Change> listener) {}
    }

    @Test
    void theListNumbersEveryRival() {
        assertThat(commands.list(ANA))
                .isEqualTo("1. Grak the Tested, level 7, hunts Ana: away\n2. Morn the Tested, level 9, hunts Bo: away");
        rivals.known.clear();
        assertThat(commands.list(ANA)).isEqualTo("There are no rivals.");
    }

    @Test
    void aNumberMeansTheRivalThatWasShown() {
        commands.list(ANA);
        rivals.end(new UUID(1, 1));

        assertThat(commands.send(ANA, "1")).isEqualTo("That rival is gone.");
        assertThat(commands.send(ANA, "2")).isEqualTo("Morn the Tested is on its way to Bo.");
        assertThat(commands.send(ANA, "2")).startsWith("Morn the Tested cannot be sent now.");
        assertThat(commands.end(ANA, "2")).isEqualTo("Ended Morn the Tested.");
        assertThat(rivals.known).isEmpty();
    }

    @Test
    void aNumberThatWasNotShownDoesNothing() {
        assertThat(commands.end(ANA, "1"))
                .isEqualTo("There is no rival 1 in the list you were shown. Look at the list again.");
        commands.list(ANA);
        for (String number : List.of("0", "3", "x")) {
            assertThat(commands.end(ANA, number)).startsWith("There is no rival " + number);
        }
        assertThat(rivals.known).hasSize(2);
    }

    @Test
    void anEndThatIsNotSavedIsNotCalledDone() {
        rivals.saving = false;
        commands.list(ANA);

        assertThat(commands.end(ANA, "1")).startsWith("Could not end Grak the Tested.");
        assertThat(commands.forget(ANA, ANA)).startsWith("Could not end every rival of Ana.");
    }

    @Test
    void forgettingEndsAllRivalsOfAPlayer() {
        assertThat(commands.forget(ANA, ANA)).isEqualTo("Ana has no rivals any more.");
        assertThat(rivals.known).extracting(Rival::player).containsExactly(BO);
    }

    @Test
    void aPlayerSeesTheirOwnRivals() {
        Rival met = rivals.known.get(0).coming(NOW).out(new UUID(7, 7), 7, NOW);
        rivals.known.set(0, met.won(NOW));

        assertThat(own.page(ANA).subtitle()).isEqualTo("Creatures that hunt you.");
        var cards = own.page(ANA).cards();
        assertThat(cards).hasSize(2);
        assertThat(cards.get(1).title()).isEqualTo("Grak the Tested");
        assertThat(cards.get(1).corner()).isEqualTo("Lv 8");
        assertThat(cards.get(1).body())
                .isEqualTo("Example Role. Beat you again: 1. Escaped you: 0. It killed you and remembers it.");
        assertThat(cards.get(1).note()).isEqualTo("Away");

        rivals.known.set(0, met);
        assertThat(own.page(ANA).cards().get(1).note()).isEqualTo("Hunting you now");
        rivals.known.set(0, met.left(NOW).coming(NOW));
        assertThat(own.page(ANA).cards().get(1).note()).isEqualTo("On its way");
    }

    @Test
    void aRivalsCardListsItsScars() {
        Rival met = rivals.known.get(0).coming(NOW).out(new UUID(7, 7), 7, NOW).fought();
        Rival burnt = met.struckDown(3, java.util.Map.of("Fire", 5.0), NOW);
        rivals.known.set(0, burnt);

        assertThat(own.page(ANA).cards().get(1).body())
                .isEqualTo(
                        "Example Role. Beat you again: 0. Escaped you: 1. Scars: Fire. It killed you and remembers it.");

        rivals.known.set(
                0,
                burnt.coming(NOW)
                        .out(new UUID(7, 8), 7, NOW)
                        .fought()
                        .struckDown(3, java.util.Map.of("Ice", 5.0), NOW));
        assertThat(own.page(ANA).cards().get(1).body())
                .endsWith("Escaped you: 2. Scars: Fire, Ice. It killed you and remembers it.");

        rivals.known.set(0, burnt.sentAfter());
        assertThat(own.page(ANA).cards().get(1).body()).endsWith("Scars: Fire. It was set on you.");
    }

    @Test
    void aPlayerSwitchesRivalsOffAndOn() {
        HubSession hub = new HubSession(ANA, List.of(own));
        var before = own.page(ANA).cards().get(0);
        assertThat(before.title()).isEqualTo("Rivals may hunt me");
        assertThat(before.note()).isEqualTo("On");

        assertThat(hub.act(before.action()).notice()).isEqualTo("No rival will hunt you. Those you have wait.");
        assertThat(rivals.refused(ANA)).isTrue();
        var after = own.page(ANA).cards().get(0);
        assertThat(after.note()).isEqualTo("Off");
        assertThat(hub.act(after.action()).notice()).isEqualTo("Rivals may hunt you again.");
        assertThat(rivals.refused(ANA)).isFalse();
    }

    @Test
    void anAdminSendsEndsAndForgetsInTheTab() {
        HubSession hub = new HubSession(ANA, List.of(admin));

        assertThat(hub.act("send|" + new UUID(1, 2)).notice()).isEqualTo("Morn the Tested is on its way to Bo.");
        assertThat(admin.page(ANA).cards())
                .as("one that is coming cannot be sent")
                .noneMatch(card -> card.action().equals("send|" + new UUID(1, 2)));
        String end = "end|" + new UUID(1, 2);
        assertThat(hub.act(end).notice()).isEqualTo("Press End again to confirm.");
        assertThat(hub.act(end).notice()).isEqualTo("Ended Morn the Tested.");
        String forget = "forget|" + ANA.value();
        assertThat(hub.act(forget).notice()).isEqualTo("Press Forget again to confirm.");
        assertThat(hub.act(forget).notice()).isEqualTo("Ana has no rivals any more.");
        assertThat(rivals.known).isEmpty();
        assertThat(hub.act(end).notice()).as("a page left open").isEqualTo("That is no longer available.");
        assertThat(admin.act(ANA, end)).isEqualTo("That rival is gone.");
    }

    @Test
    void theAdminTabDoesNothingOnceTheRightIsGone() {
        allowed = false;

        assertThat(admin.page(ANA).cards()).isEmpty();
        assertThat(admin.act(ANA, "end|" + new UUID(1, 1))).isEqualTo("You may not do that.");
        assertThat(rivals.known).hasSize(2);
    }

    @Test
    void forgettingAsksAgainWhenThePlayerHasAnotherRivalByNow() {
        String shown = forgetStakes();
        rivals.known.add(Rival.made(new UUID(1, 3), ANA, "Example_Role", "Zul", 3, NOW));

        assertThat(forgetStakes()).isNotEqualTo(shown);
    }

    // The stakes of the card that forgets Ana's rivals.
    private String forgetStakes() {
        return admin.page(BO).cards().stream()
                .filter(card -> card.action().equals("forget|" + ANA.value()))
                .findFirst()
                .orElseThrow()
                .stakes();
    }

    @Test
    void theSecondPressDoesNotForgetARivalThatWasNotShown() {
        allowed = true;
        forgetStakes();
        var session = new HubSession(BO, List.of(admin));
        String forget = "forget|" + ANA.value();
        session.act(forget);
        rivals.known.add(Rival.made(new UUID(1, 3), ANA, "Example_Role", "Zul", 3, NOW));

        assertThat(session.act(forget).notice()).contains("again");
        assertThat(rivals.known).hasSize(3);
    }

    @Test
    void endingARivalShowsWhomItHuntsAsWhatIsConfirmed() {
        allowed = true;
        forgetStakes();

        assertThat(admin.page(BO).cards())
                .filteredOn(card -> card.action().startsWith("end|"))
                .isNotEmpty()
                .allSatisfy(card -> assertThat(card.stakes()).hasSize(36));
    }
}
