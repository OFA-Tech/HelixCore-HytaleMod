package net.ofatech.helixcore.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class LockOrderTest {

    // The order of docs/locks.md: homes ask flags under their lock, so flags may call nobody under theirs.
    @Test
    void theFlagsLockIsTheInnermostSoItTellsAndAsksWithNoLock() {
        net.ofatech.helixcore.application.progress.FlagService flags =
                new net.ofatech.helixcore.application.progress.FlagService(
                        new net.ofatech.helixcore.domain.ports.FlagStore() {
                            @Override
                            public Set<String> load() {
                                return Set.of();
                            }

                            @Override
                            public void save(Set<String> set) {}
                        });
        flags.game(
                name -> {
                    Locks.note(broken, "game has");
                    return false;
                },
                (name, on) -> Locks.note(broken, "game set"));
        flags.onRaised(name -> Locks.note(broken, "raised"));

        flags.has("met_the_king");
        flags.set("met_the_king", true);

        Locks.assertNone(broken);
    }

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
    void anAbilitysGettersAreReadWithNoLock() {
        for (Activation activation : Activation.values()) {
            String id = "demo:" + activation.name().toLowerCase(java.util.Locale.ROOT);
            abilities.register(noting(id, activation));
            abilities.grant(ANA, id);
            abilities.nextMode(ANA, id);
            abilities.use(ANA, id);
            abilities.use(ANA, id);
        }

        Locks.assertNone(broken);
    }

    private Ability noting(String id, Activation activation) {
        return new Ability(id, activation) {
            @Override
            public String displayName() {
                Locks.note(broken, "displayName");
                return "Noting";
            }

            @Override
            public List<net.ofatech.helixcore.domain.model.ability.ItemCost> items() {
                Locks.note(broken, "items");
                return List.of();
            }

            @Override
            public String category() {
                Locks.note(broken, "category");
                return "Demo";
            }

            @Override
            public net.ofatech.helixcore.domain.model.ability.Charge charge() {
                Locks.note(broken, "charge");
                return super.charge();
            }

            @Override
            public List<String> modes() {
                Locks.note(broken, "modes");
                return List.of("a", "b");
            }

            @Override
            public int dailyUses() {
                Locks.note(broken, "dailyUses");
                return 9;
            }

            @Override
            public java.time.Duration cooldown(net.ofatech.helixcore.domain.model.ability.AbilityInstance instance) {
                Locks.note(broken, "cooldown");
                return java.time.Duration.ZERO;
            }

            @Override
            public Optional<net.ofatech.helixcore.domain.model.ability.Cost> cost() {
                Locks.note(broken, "cost");
                return Optional.of(new net.ofatech.helixcore.domain.model.ability.Cost("mana", 1));
            }

            @Override
            public double maxMastery() {
                Locks.note(broken, "maxMastery");
                return 5;
            }
        };
    }

    @Test
    void aGetterThatThrowsRefusesTheUseIsLoggedAndCostsNothing() {
        List<String> log = new ArrayList<>();
        List<Object> spent = new ArrayList<>();
        AbilityService service = new AbilityService(
                TestTables.fresh(),
                abilityStore(),
                (Energy) Proxy.newProxyInstance(
                        getClass().getClassLoader(), new Class<?>[] {Energy.class}, (proxy, method, args) -> {
                            spent.add(method.getName());
                            return method.getReturnType() == boolean.class ? true : 0.0;
                        }),
                Clock.systemUTC());
        service.log(log::add);
        service.register(new Ability("demo:broken", Activation.PRESS) {
            @Override
            public Optional<net.ofatech.helixcore.domain.model.ability.Cost> cost() {
                throw new IllegalStateException("no price");
            }
        });
        service.grant(ANA, "demo:broken");

        assertThat(service.use(ANA, "demo:broken").error().code()).isEqualTo("Ability.Failed");

        assertThat(spent).isEmpty();
        assertThat(log).singleElement().asString().contains("demo:broken", "no price");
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

    @Test
    void aCheckThatAsksProgressWhileANodeNeedingMasteryIsBoughtFreezesNeither() throws Exception {
        abilities.register(ability("demo:jab", Activation.PRESS));
        abilities.grant(ANA, "demo:jab");
        CountDownLatch checking = new CountDownLatch(1);
        CountDownLatch buying = new CountDownLatch(1);
        abilities.beforeUse((player, ability) -> {
            checking.countDown();
            await(buying);
            progress.addSkillPoints(player, 1);
            return Optional.empty();
        });
        progress.requirements(player -> facts(() -> {
            buying.countDown();
            await(checking);
            abilities.of(player);
        }));
        progress.register(new SkillTree(
                "demo:tree",
                "Tree",
                List.of(new SkillTree.Node("root", "Root", 0, Set.of(), List.of())
                        .withNeeds(List.of(new Requirement.Mastery("demo:jab", 0, "Jab mastery"))))));

        Thread using = daemon(() -> abilities.use(ANA, "demo:jab"));
        Thread bought = daemon(() -> progress.buy(ANA, "demo:tree", "root"));
        using.join(15_000);
        bought.join(15_000);

        assertThat(List.of(using.isAlive(), bought.isAlive())).containsExactly(false, false);
    }

    @Test
    void factsChecksAndTraitsAreAskedWithNoLock() {
        abilities.register(ability("demo:jab", Activation.PRESS));
        abilities.grant(ANA, "demo:jab");
        abilities.beforeUse((player, ability) -> {
            Locks.note(broken, "check");
            return Optional.empty();
        });
        abilities.traits((player, trait) -> {
            Locks.note(broken, "trait " + trait);
            return 0;
        });
        progress.requirements(player -> facts(() -> Locks.note(broken, "fact")));
        progress.register(new SkillTree(
                "demo:tree",
                "Tree",
                List.of(
                        new SkillTree.Node("root", "Root", 0, Set.of(), List.of()),
                        new SkillTree.Node("asks", "Asks", 0, Set.of(), List.of())
                                .withNeeds(List.of(
                                        new Requirement.Level(1),
                                        new Requirement.InStanding("karma", -1, 1, "Karma"),
                                        new Requirement.HasTrait("t", 1, "T"),
                                        new Requirement.Chosen("c", "C"),
                                        new Requirement.Mastery("demo:jab", 1, "Jab"),
                                        new Requirement.OwnsNode("demo:tree", "root", "Root"),
                                        new Requirement.WorldFlag("f", "F"),
                                        new Requirement.Aged("a", 1, "A"))))));

        abilities.use(ANA, "demo:jab");
        progress.buy(ANA, "demo:tree", "root");
        var bought = progress.buy(ANA, "demo:tree", "asks");

        Locks.assertNone(broken);
        assertThat(bought.isSuccess()).as("%s", bought).isTrue();
    }

    @Test
    void aPressSeenAsSwitchingOffNeverSwitchesOnUnchecked() {
        abilities.register(ability("demo:aura", Activation.TOGGLE));
        abilities.grant(ANA, "demo:aura");
        abilities.use(ANA, "demo:aura");
        abilities.beforeUse((player, ability) -> Optional.of("Silenced."));
        boolean[] once = {true};
        abilities.traits((player, trait) -> {
            if (once[0]) {
                once[0] = false;
                abilities.use(ANA, "demo:aura");
            }
            return 0;
        });

        var late = abilities.use(ANA, "demo:aura");

        assertThat(late.isSuccess()).isFalse();
        assertThat(abilities.of(ANA).instance("demo:aura").toggled()).isFalse();
    }

    // Answers that meet every need, telling the test each time one is asked.
    private static Requirement.Facts facts(Runnable asked) {
        return (Requirement.Facts) Proxy.newProxyInstance(
                LockOrderTest.class.getClassLoader(),
                new Class<?>[] {Requirement.Facts.class},
                (proxy, method, args) -> {
                    asked.run();
                    Class<?> type = method.getReturnType();
                    return type == int.class
                            ? 5
                            : type == long.class
                                    ? 5L
                                    : type == double.class ? 1.0 : type == boolean.class ? true : Optional.empty();
                });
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
