package net.ofatech.helixcore.application.tracking;

import static net.ofatech.helixcore.application.contract.ContractWorld.ANA;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.contract.ContractWorld;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.infrastructure.persistence.JsonStateStore;
import net.ofatech.helixcore.infrastructure.persistence.PlayerValues;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.Test;

public class GoalsTest {

    private final ContractWorld world = new ContractWorld();
    private final ProgressService progress = progress();
    private final Goals goals = new Goals(progress, world.words, player -> world.ana, (player, group) -> true);

    @Test
    void aStartedQuestIsTrackedByItsOpenTaskAndLeavesTheBoxOnceClaimed() {
        progress.register(new Quest(
                "demo:hunt",
                "Hunt",
                List.of(new Quest.Task("demo:fed", 2), new Quest.Task("demo:howl", 1)),
                0,
                List.of()));
        assertThat(goals.of(ANA)).isEmpty();
        progress.start(ANA, "demo:hunt");

        assertThat(line()).isEqualTo("Fed 0/2");
        progress.count(ANA, "demo:fed", 5);
        assertThat(line()).isEqualTo("Howl 0/1");
        progress.count(ANA, "demo:howl", 1);
        assertThat(line()).isEqualTo("Ready to claim");
        assertThat(goals.of(ANA))
                .singleElement()
                .satisfies(
                        goal -> assertThat(List.of(goal.done(), goal.target())).containsExactly(3, 3));
        progress.claim(ANA, "demo:hunt");

        assertThat(goals.find(ANA, "quest:demo:hunt")).isEmpty();
    }

    private String line() {
        return goals.find(ANA, "quest:demo:hunt").orElseThrow().line();
    }

    @Test
    void aRunningContractIsAGoalAndAnOfferedOneIsNot() {
        world.offerDelivery();
        assertThat(goals.of(ANA)).isEmpty();

        var peace = new ContractWorld();
        var signed = peace.signedPeace();
        assertThat(new Goals(progress, peace.words, player -> peace.ana, (player, group) -> true).of(ANA))
                .singleElement()
                .satisfies(
                        goal -> assertThat(goal.action()).isEqualTo("track|contract:" + peace.ana + ":" + signed.id()));
    }

    public static ProgressService progress() {
        TestSaves saves = new TestSaves();
        PlayerValues data = saves.players();
        AbilityService abilities = new AbilityService(
                TestTables.fresh(),
                new AbilityStore() {
                    @Override
                    public PlayerAbilities load(PlayerId player) {
                        return PlayerAbilities.EMPTY;
                    }

                    @Override
                    public void save(PlayerId player, PlayerAbilities value) {}
                },
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 0;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return true;
                    }
                },
                Clock.systemUTC());
        return new ProgressService(
                TestTables.fresh(),
                new JsonStateStore<>(data, "skills", SkillTree.State.class, SkillTree.State.EMPTY),
                new JsonStateStore<>(data, "quests", Quest.State.class, Quest.State.EMPTY),
                new PowerService(TestTables.fresh(), abilities, (player, values) -> {}));
    }
}
