package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.application.progress.SignalService;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.infrastructure.persistence.JsonStateStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.Test;

class SharedSignalTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));

    @Test
    void aSharedSignalCountsForTheMemberNearbyButNoModIsToldTheyDidIt() {
        var playerData = new TestSaves().players();
        AbilityService abilities = new AbilityService(
                TestTables.fresh(), unused(AbilityStore.class), unused(Energy.class), Clock.systemUTC());
        ProgressService progress = new ProgressService(
                TestTables.fresh(),
                new JsonStateStore<>(playerData, "skills", SkillTree.State.class, SkillTree.State.EMPTY),
                new JsonStateStore<>(playerData, "quests", Quest.State.class, Quest.State.EMPTY),
                new PowerService(TestTables.fresh(), abilities, (player, values) -> {}));
        SignalService signals = new SignalService(Runnable::run, System::nanoTime, (message, error) -> {});
        progress.teller(signals::tell);
        List<PlayerId> told = new ArrayList<>();
        signals.listen("mymod", "kill", event -> told.add(event.player()));
        List<PlayerId> counted = new ArrayList<>();
        progress.onSignal((player, signal, amount) -> counted.add(player));
        List<PlayerId> paid = new ArrayList<>();
        progress.onExperience((player, signal, amount) -> {
            if (signal.equals("kill")) {
                paid.add(player);
            }
        });

        GroupService groups = new GroupService(
                TestTables.fresh(),
                new MemoryGroupStore(),
                new PowerService(TestTables.fresh(), abilities, (player, values) -> {}),
                (center, others, radius) -> Set.copyOf(others),
                Clock.systemUTC());
        groups.register(new Group.Type("pack", "Pack", 3, List.of("alpha"), true, true, 7));
        groups.follow(progress);
        progress.register(new Quest("my:hunt", "Hunt", List.of(new Quest.Task("kill", 5)), 0, List.of()));
        groups.share("kill", 48);
        groups.reward("kill", 5);
        groups.load(ANA);
        groups.load(BO);
        groups.create(ANA, "pack", "Night Pack");
        groups.invite(ANA, BO);
        groups.accept(BO);
        counted.clear();
        progress.start(BO, "my:hunt");

        progress.signal(ANA, "kill", 1);

        assertThat(counted).containsExactlyInAnyOrder(ANA, BO);
        assertThat(told).containsExactly(ANA);
        assertThat(progress.quests(BO).progress().get("my:hunt")).containsEntry("kill", 1);
        assertThat(paid).containsExactlyInAnyOrder(ANA, BO);
        long xp = groups.of(ANA).orElseThrow().xp();
        assertThat(xp).isPositive();

        counted.clear();
        paid.clear();
        told.clear();
        progress.signal(ANA, "kill", 1, SignalService.Details.NONE, false);

        assertThat(counted).containsExactlyInAnyOrder(ANA, BO);
        assertThat(told).containsExactly(ANA);
        assertThat(progress.quests(BO).progress().get("my:hunt")).containsEntry("kill", 2);
        assertThat(paid).isEmpty();
        assertThat(groups.of(ANA).orElseThrow().xp()).isEqualTo(xp);
    }

    private static <T> T unused(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getReturnType() == double.class) {
                return 0.0;
            }
            return method.getName().equals("load")
                    ? net.ofatech.helixcore.domain.model.ability.PlayerAbilities.EMPTY
                    : null;
        }));
    }
}
