package net.ofatech.helixcore.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.combo.Combo;
import net.ofatech.helixcore.domain.model.combo.ComboMatch;
import net.ofatech.helixcore.domain.model.combo.ComboStep;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class LockOrderTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final List<String> broken = new ArrayList<>();
    private final AbilityService abilities =
            new AbilityService(TestTables.fresh(), abilityStore(), proxy(Energy.class), Clock.systemUTC());
    private Runnable onPowers = () -> {};

    private final ProgressService progress =
            new ProgressService(TestTables.fresh(), memory(SkillTree.State.EMPTY), memory(Quest.State.EMPTY), powers());

    private PowersApi powers() {
        return (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("set")) {
                        Locks.note(broken, "powers.set " + args[1]);
                        onPowers.run();
                        abilities.setSource((PlayerId) args[0], (String) args[1], Set.of());
                    }
                    return null;
                });
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> port) {
        return (T) Proxy.newProxyInstance(
                port.getClassLoader(),
                new Class<?>[] {port},
                (proxy, method, args) -> method.getReturnType() == boolean.class ? true : 0.0);
    }

    private static AbilityStore abilityStore() {
        return new AbilityStore() {
            @Override
            public PlayerAbilities load(PlayerId player) {
                return PlayerAbilities.EMPTY;
            }

            @Override
            public void save(PlayerId player, PlayerAbilities value) {}
        };
    }

    private static <T> StateStore<T> memory(T empty) {
        Map<PlayerId, T> saved = new HashMap<>();
        return new StateStore<>() {
            @Override
            public T load(PlayerId player) {
                return saved.getOrDefault(player, empty);
            }

            @Override
            public void save(PlayerId player, T value) {
                saved.put(player, value);
            }
        };
    }

    private Ability ability(String id, Activation activation) {
        return new Ability(id, activation) {
            @Override
            public void onUse(PlayerId player, AbilityUse use) {
                Locks.note(broken, "onUse " + id() + " " + use.kind());
            }

            @Override
            public void onCombo(PlayerId player, ComboMatch match) {
                Locks.note(broken, "onCombo");
            }
        };
    }

    @Test
    void anAbilitysCallbacksRunWithNoLockInTheOrderTheyHad() {
        List<String> order = new ArrayList<>();
        abilities.register(ability("demo:jab", Activation.PRESS));
        abilities.register(ability("demo:aura", Activation.TOGGLE));
        abilities.register(new Combo(
                "demo:twice",
                List.of(
                        ComboStep.of("demo:jab", java.time.Duration.ofMinutes(1)),
                        ComboStep.of("demo:jab", java.time.Duration.ofMinutes(1))),
                "demo:aura"));
        abilities.onChange(player -> {
            Locks.note(broken, "listener");
            order.add("changed");
        });
        abilities.onSignal((player, signal) -> {
            Locks.note(broken, "signal " + signal);
            order.add(signal);
        });

        abilities.grant(ANA, "demo:jab");
        abilities.grant(ANA, "demo:aura");
        abilities.setSlot(ANA, 1, "demo:jab");
        order.clear();
        abilities.use(ANA, "demo:jab");
        abilities.use(ANA, "demo:jab");
        abilities.use(ANA, "demo:aura");
        abilities.revoke(ANA, "demo:aura");

        Locks.assertNone(broken);
        assertThat(order).startsWith("changed", "ability:demo:jab", "changed", "ability:demo:jab", "combo:demo:twice");
    }

    @Test
    void progressGivesPowersWithNoLock() {
        progress.register(new SkillTree(
                "demo:tree", "Tree", List.of(new SkillTree.Node("root", "Root", 1, Set.of(), List.of()))));
        progress.register(new Quest("demo:quest", "Quest", List.of(new Quest.Task("demo:fed", 1)), 1, List.of()));
        progress.load(ANA);
        progress.addSkillPoints(ANA, 1);
        progress.buy(ANA, "demo:tree", "root");
        progress.signal(ANA, "demo:fed", 1);
        progress.claim(ANA, "demo:quest");
        progress.respec(ANA, "demo:tree");

        Locks.assertNone(broken);
    }

    @Test
    void usingAnAbilityWhileBuyingANodeFreezesNeither() throws Exception {
        abilities.register(ability("demo:jab", Activation.PRESS));
        abilities.grant(ANA, "demo:jab");
        progress.register(new SkillTree(
                "demo:tree", "Tree", List.of(new SkillTree.Node("root", "Root", 0, Set.of(), List.of()))));
        CountDownLatch used = new CountDownLatch(1);
        CountDownLatch bought = new CountDownLatch(1);
        abilities.onSignal((player, signal) -> {
            used.countDown();
            await(bought);
            progress.count(player, signal, 1);
        });
        onPowers = () -> {
            bought.countDown();
            await(used);
        };

        Thread using = daemon(() -> abilities.use(ANA, "demo:jab"));
        Thread buying = daemon(() -> progress.buy(ANA, "demo:tree", "root"));
        using.join(10_000);
        buying.join(10_000);

        assertThat(List.of(using.isAlive(), buying.isAlive())).containsExactly(false, false);
    }

    private static Thread daemon(Runnable work) {
        Thread thread = new Thread(work);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
