package net.ofatech.helixcore.application.tracking;

import static net.ofatech.helixcore.application.contract.ContractWorld.ANA;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.HubTrackingApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Tracked;
import net.ofatech.helixcore.application.contract.ContractWorld;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class TrackerTest {

    private static final String QUEST = "quest:demo:hunt";

    private final ContractWorld world = new ContractWorld();
    private final ProgressService progress = GoalsTest.progress();
    private final Map<PlayerId, TrackedGoal> saved = new HashMap<>();
    private final Box box = new Box();
    private final List<String> errors = new ArrayList<>();
    private net.ofatech.controlcore.domain.event.Subscription hunt;
    private Tracker tracker = tracker();

    // ControlCore's box, as its interface promises it.
    private static final class Box implements HubTrackingApi {
        final Map<PlayerId, Tracked> boxes = new HashMap<>();
        boolean refuses;

        @Override
        public HubTrackingApi actingFor(PlayerId player) {
            return this;
        }

        @Override
        public void track(PlayerId player, Tracked tracked) {
            if (refuses) {
                throw new IllegalStateException("no");
            }
            boxes.put(player, tracked);
        }

        @Override
        public void update(PlayerId player, String id, Tracked tracked) {
            boxes.computeIfPresent(player, (key, old) -> old.id().equals(id) ? tracked : old);
        }

        @Override
        public void end(PlayerId player, String id) {
            boxes.computeIfPresent(player, (key, old) -> old.id().equals(id) ? null : old);
        }

        @Override
        public Optional<String> of(PlayerId player) {
            return Optional.ofNullable(boxes.get(player)).map(Tracked::id);
        }

        String line(PlayerId player) {
            Tracked tracked = boxes.get(player);
            return tracked == null ? null : tracked.line().fallbackText();
        }
    }

    private Tracker tracker() {
        return tracker(
                new Goals(progress, world.words, player -> world.ana, (player, group) -> group.equals(world.ana)));
    }

    private Tracker tracker(Goals goals) {
        StateStore<TrackedGoal> store = new StateStore<>() {
            @Override
            public TrackedGoal load(PlayerId player) {
                return saved.getOrDefault(player, TrackedGoal.NONE);
            }

            @Override
            public void save(PlayerId player, TrackedGoal state) {
                saved.put(player, state);
            }
        };
        return new Tracker(goals, new ControlCoreGoalBox(box), store, (message, cause) -> errors.add(message));
    }

    private void started() {
        hunt = progress.register(
                "demo", 0, new Quest("demo:hunt", "Hunt", List.of(new Quest.Task("demo:fed", 2)), 0, List.of()));
        progress.start(ANA, "demo:hunt");
    }

    private void tick() {
        tracker.tick(List.of(ANA));
    }

    @Test
    void aTrackedQuestFollowsItsCountAndLeavesOnceClaimed() {
        started();

        assertThat(tracker.press(ANA, QUEST)).contains("Hunt", "on your screen");
        assertThat(box.line(ANA)).isEqualTo("Fed 0/2");
        progress.count(ANA, "demo:fed", 2);
        tick();
        assertThat(box.line(ANA)).isEqualTo("Ready to claim");
        progress.claim(ANA, "demo:hunt");
        tick();

        assertThat(box.boxes).isEmpty();
        assertThat(saved.get(ANA)).isEqualTo(TrackedGoal.NONE);
        assertThat(tracker.tracking(ANA)).isEmpty();
    }

    @Test
    void aQuestWhosePackIsRemovedLeavesTheBox() {
        started();
        tracker.press(ANA, QUEST);

        hunt.close();
        tick();

        assertThat(box.boxes).isEmpty();
        assertThat(saved.get(ANA)).isEqualTo(TrackedGoal.NONE);
    }

    @Test
    void aPlayerWhoLeavesAndComesBackHasItStill() {
        started();
        tracker.press(ANA, QUEST);

        tracker.tick(List.of());
        progress.count(ANA, "demo:fed", 1);
        tick();

        assertThat(box.line(ANA)).isEqualTo("Fed 1/2");
    }

    @Test
    void afterARestartTheChosenGoalIsPutBack() {
        started();
        tracker.press(ANA, QUEST);

        box.boxes.clear();
        tracker = tracker();
        tick();

        assertThat(box.line(ANA)).isEqualTo("Fed 0/2");
    }

    @Test
    void aBoxTurnedOffStaysOffAlsoAfterARestart() {
        started();
        tracker.press(ANA, QUEST);

        box.boxes.clear();
        tick();
        assertThat(saved.get(ANA)).isEqualTo(TrackedGoal.NONE);
        tracker = tracker();
        tick();

        assertThat(box.boxes).isEmpty();
    }

    @Test
    void anotherModsBoxIsNeverTakenBack() {
        started();
        tracker.press(ANA, QUEST);
        Tracked other = Tracked.of(
                "vampires:hunt",
                net.ofatech.controlcore.domain.model.text.Text.of("Night"),
                net.ofatech.controlcore.domain.model.text.Text.of("Feed"));

        // Also when another mod tracked before our first look after a restart.
        box.boxes.put(ANA, other);
        tracker = tracker();
        tick();

        assertThat(box.boxes.get(ANA)).isEqualTo(other);
        assertThat(saved.get(ANA)).isEqualTo(TrackedGoal.NONE);
    }

    @Test
    void whenControlCoreRefusesNothingIsSaved() {
        started();
        box.refuses = true;

        assertThat(tracker.press(ANA, QUEST)).contains("could not");
        tick();

        assertThat(saved).isEmpty();
        assertThat(box.boxes).isEmpty();
        assertThat(errors).hasSize(1);
    }

    @Test
    void aGoalThatIsGoneIsRefused() {
        assertThat(tracker.press(ANA, QUEST)).contains("nothing like that");
        assertThat(box.boxes).isEmpty();
    }

    @Test
    void theCommandTakesTheQuestIdOrTheName() {
        started();

        assertThat(tracker.command(ANA, "demo:hunt")).contains("on your screen");
        assertThat(tracker.command(ANA, "hunt")).contains("on your screen");
        assertThat(tracker.command(ANA, "nothing")).contains("nothing like that");
        assertThat(tracker.names(ANA)).containsExactly("Hunt");
    }

    @Test
    void theQuestTabTracksAStartedQuestAndShowsThatItDid() {
        started();
        var tab = net.ofatech.helixcore.application.hud.HubTabs.quests(progress, tracker);
        String action = tab.page(ANA).cards().get(0).action();

        new net.ofatech.helixcore.application.hud.HubSession(ANA, List.of(tab)).act(action);

        assertThat(box.line(ANA)).isEqualTo("Fed 0/2");
        assertThat(tab.page(ANA).cards().get(0).button()).isEmpty();
    }

    @Test
    void aContractThatEndsLeavesTheBox() {
        var signed = world.signedPeace();
        tracker.press(ANA, "contract:" + world.ana + ":" + signed.id());
        tick();
        assertThat(box.boxes).containsKey(ANA);

        world.contracts.cancel(ANA, world.ana, signed.id());
        world.contracts.cancel(net.ofatech.helixcore.application.contract.ContractWorld.BO, world.bo, signed.id());
        tick();

        assertThat(box.boxes).isEmpty();
        assertThat(saved.get(ANA)).isEqualTo(TrackedGoal.NONE);
    }

    @Test
    void aTrackedContractStaysWhenAnotherGroupIsSelected() {
        var signed = world.signedPeace();
        Goals goals = new Goals(progress, world.words, player -> "another", (player, group) -> true);

        assertThat(goals.find(ANA, "contract:" + world.ana + ":" + signed.id())).isPresent();
        assertThat(goals.of(ANA)).isEmpty();
    }

    @Test
    void anotherModTracksAGoalAndIsToldWhyNot() {
        started();
        net.ofatech.helixcore.api.TrackingApi api = tracker;

        assertThat(api.track(ANA, "no such goal").error().code()).isEqualTo("Goals.Gone");
        box.refuses = true;
        assertThat(api.track(ANA, "Hunt").error().code()).isEqualTo("Goals.Refused");
        box.refuses = false;
        assertThat(api.track(ANA, "Hunt").value()).isEqualTo("Hunt");
        assertThat(box.line(ANA)).isEqualTo("Fed 0/2");
        assertThat(saved.get(ANA)).isEqualTo(new TrackedGoal(QUEST));
    }

    @Test
    void aContractOfAGroupNotSelectedIsTrackedByItsId() {
        var signed = world.signedPeace();
        Goals elsewhere = new Goals(progress, world.words, player -> "another", (player, group) -> true);
        Tracker other = tracker(elsewhere);

        assertThat(other.track(ANA, "contract:" + world.ana + ":" + signed.id()).isSuccess())
                .isTrue();
    }
}
