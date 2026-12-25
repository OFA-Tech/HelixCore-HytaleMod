package net.ofatech.helixcore.application;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.application.ability.DiscoveryService;
import net.ofatech.helixcore.application.duel.DuelService;
import net.ofatech.helixcore.application.genetics.GeneticsService;
import net.ofatech.helixcore.application.group.BondService;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.application.power.UniqueService;
import net.ofatech.helixcore.application.progress.ChoiceService;
import net.ofatech.helixcore.application.progress.LevelService;
import net.ofatech.helixcore.domain.model.ability.Discovery;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.model.power.Unique;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute;
import net.ofatech.helixcore.domain.ports.BondStore;
import net.ofatech.helixcore.domain.ports.GeneticsStore;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.UniqueStore;
import org.junit.jupiter.api.Test;

/** Powers, signals, notices and questions to the world go out with no service lock held. */
class ServiceCallsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));

    private final List<String> broken = new ArrayList<>();
    private final NeedService.Warnings notices = (player, title, body) -> Locks.note(broken, "notice " + body);

    private void signal(PlayerId player, String name) {
        Locks.note(broken, "signal " + name);
    }

    @SuppressWarnings("unchecked")
    private <T> T watched(Class<T> port) {
        return (T) Proxy.newProxyInstance(port.getClassLoader(), new Class<?>[] {port}, (proxy, method, args) -> {
            Class<?> gives = method.getReturnType();
            if (method.getName().equals("trait")) {
                return 1.0;
            }
            Locks.note(broken, method.getName());
            return gives == double.class ? (Object) 1.0 : gives == boolean.class ? (Object) false : null;
        });
    }

    @Test
    void discoveries() {
        Map<PlayerId, Discovery.State> saved = new HashMap<>();
        DiscoveryService discoveries = new DiscoveryService(
                new StateStore<>() {
                    @Override
                    public Discovery.State load(PlayerId player) {
                        return saved.getOrDefault(player, Discovery.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Discovery.State state) {
                        saved.put(player, state);
                    }
                },
                watched(PowersApi.class),
                (player, ability) -> false,
                watched(PlayerFacts.class),
                ability -> ability,
                this::signal,
                notices,
                new java.util.Random() {
                    @Override
                    public double nextDouble() {
                        return 0;
                    }
                });
        discoveries.register(new Discovery("grimoire", "Grimoire", List.of("ember", "ball"), 1, 1, 1, 1));

        discoveries.onSignal(ANA, "ability:ember");
        discoveries.load(ANA);

        Locks.assertNone(broken);
    }

    @Test
    void duels() {
        DuelService duels = new DuelService(this::signal, notices, Clock.systemUTC());

        duels.challenge(ANA, BO);
        duels.accept(BO);
        duels.giveUp(ANA);
        duels.challenge(ANA, BO);
        duels.accept(BO);
        duels.onHit(ANA, BO, 100, 5);
        duels.challenge(ANA, BO);
        duels.accept(BO);
        duels.forget(ANA);

        Locks.assertNone(broken);
    }

    @Test
    void bonds() {
        List<Bond> saved = new ArrayList<>();
        BondService bonds = new BondService(
                TestTables.fresh(),
                new BondStore() {
                    @Override
                    public Collection<Bond> load() {
                        return List.copyOf(saved);
                    }

                    @Override
                    public void save(Collection<Bond> all) {
                        saved.clear();
                        saved.addAll(all);
                    }
                },
                watched(PowersApi.class),
                (player, other) -> true,
                this::signal,
                notices,
                Clock.systemUTC());
        bonds.register(new Bond.Kind("oath", "Oath", 1, 0, List.of(new Bond.Stage("New", 0, "Sworn.", List.of()))));

        bonds.offer(ANA, BO, "oath");
        bonds.accept(BO);
        bonds.tick(ANA);
        bonds.end(ANA, BO, "oath");

        Locks.assertNone(broken);
    }

    private <T> StateStore<T> memory(T empty) {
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

    @Test
    void genetics() {
        Map<PlayerId, GeneticState> saved = new HashMap<>();
        GeneticsService genetics = new GeneticsService(
                TestTables.fresh(),
                new GeneticsStore() {
                    @Override
                    public GeneticState load(PlayerId player) {
                        return saved.getOrDefault(player, GeneticState.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, GeneticState state) {
                        saved.put(player, state);
                    }
                },
                watched(PowersApi.class),
                watched(PlayerFacts.class),
                new java.util.Random(1),
                Clock.systemUTC());
        genetics.register(new Race("demo:wolf", "Wolf", Map.of("demo:gene", new Race.Fixed("a", "a"))));

        genetics.load(ANA);
        genetics.pick(ANA, "demo:wolf");
        genetics.express(ANA, "demo:gene", Expression.DORMANT);
        genetics.expressFor(ANA, "demo:gene", Expression.DORMANT, Duration.ZERO);
        genetics.tick();
        genetics.reveal(ANA, "demo:gene");
        genetics.reroll(ANA, "demo:gene");
        genetics.transmit(ANA, BO, List.of("demo:gene"));
        genetics.adopt(BO, genetics.heir(ANA, BO));
        genetics.assignMixed(BO, List.of("demo:wolf"), Map.of());

        Locks.assertNone(broken);
    }

    @Test
    void choicesUniquesAndLevels() {
        ChoiceService choices = new ChoiceService(
                TestTables.fresh(), memory(Choice.State.EMPTY), watched(PowersApi.class), this::signal);
        choices.register(new Choice("class", "demo:mage", "Mage", true, List.of()));
        choices.choose(ANA, "demo:mage");
        choices.load(ANA);
        choices.clear(ANA, "class");

        Map<String, UUID> holders = new HashMap<>();
        UniqueService uniques = new UniqueService(
                TestTables.fresh(),
                new UniqueStore() {
                    @Override
                    public Map<String, UUID> load() {
                        return Map.copyOf(holders);
                    }

                    @Override
                    public void save(Map<String, UUID> all) {}
                },
                watched(PowersApi.class),
                (player, title, body) -> Locks.note(broken, "warning " + body));
        uniques.register("demo", 0, new Unique("stone", "Stone", List.of(), true));
        uniques.claim(ANA, "stone");
        uniques.load(ANA);
        uniques.onKill(BO, ANA);
        uniques.release("stone");

        LevelService levels = new LevelService(
                TestTables.fresh(), memory(Leveling.State.EMPTY), watched(PowersApi.class), watched(ProgressApi.class));
        levels.register(new Attribute("demo:agility", "Agility", 3, List.of()));
        levels.load(ANA);
        levels.addXp(ANA, 1_000);
        levels.spend(ANA, "demo:agility", 1);
        levels.onSignal(ANA, "choice:demo:mage", 1);

        Locks.assertNone(broken);
    }
}
