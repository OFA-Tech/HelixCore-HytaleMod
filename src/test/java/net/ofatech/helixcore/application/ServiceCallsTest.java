package net.ofatech.helixcore.application;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.ChoicesApi;
import net.ofatech.helixcore.api.EnergiesApi;
import net.ofatech.helixcore.api.FormsApi;
import net.ofatech.helixcore.api.LevelsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.api.SummonsApi;
import net.ofatech.helixcore.application.ability.DiscoveryService;
import net.ofatech.helixcore.application.action.ActionService;
import net.ofatech.helixcore.application.action.ConstructService;
import net.ofatech.helixcore.application.duel.DuelService;
import net.ofatech.helixcore.application.genetics.GeneticsService;
import net.ofatech.helixcore.application.group.BondService;
import net.ofatech.helixcore.application.need.AfflictionService;
import net.ofatech.helixcore.application.need.AgingService;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.application.power.FormService;
import net.ofatech.helixcore.application.power.MeterService;
import net.ofatech.helixcore.application.power.UniqueService;
import net.ofatech.helixcore.application.progress.ChoiceService;
import net.ofatech.helixcore.application.progress.LevelService;
import net.ofatech.helixcore.application.progress.ShopService;
import net.ofatech.helixcore.application.progress.StandingService;
import net.ofatech.helixcore.application.progress.TravelService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.ability.Discovery;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Blueprint;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.model.need.Affliction;
import net.ofatech.helixcore.domain.model.need.Aging;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.model.power.Meter;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.power.Unique;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute;
import net.ofatech.helixcore.domain.model.progress.Offer;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.ActionWorld;
import net.ofatech.helixcore.domain.ports.BondStore;
import net.ofatech.helixcore.domain.ports.ConstructWorld;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.GeneticsStore;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Traveller;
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
            if (gives == java.util.Set.class) {
                return java.util.Set.of("rage");
            }
            if (gives == List.class) {
                return List.of();
            }
            return gives == double.class
                    ? (Object) 1.0
                    : gives == long.class ? (Object) 0L : gives == boolean.class ? (Object) false : null;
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
                (player, ability) -> ability,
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
    @SuppressWarnings("unchecked")
    void duels() {
        DuelService duels = new DuelService(this::signal, watched(BiConsumer.class), Clock.systemUTC());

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
                    public boolean save(Collection<Bond> all) {
                        saved.clear();
                        saved.addAll(all);
                        return true;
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

        UniqueService uniques = new UniqueService(
                TestTables.fresh(),
                new UniqueStore() {
                    @Override
                    public Map<String, List<UUID>> load() {
                        return Map.of();
                    }

                    @Override
                    public void save(Map<String, List<UUID>> all) {}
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

    @Test
    void actionsAfflictionsAndAges() {
        ActionService actions = new ActionService(
                watched(ActionWorld.class),
                watched(PowersApi.class),
                watched(EnergiesApi.class),
                watched(FormsApi.class),
                watched(ProgressApi.class),
                watched(LevelsApi.class),
                watched(ChoicesApi.class),
                watched(SummonsApi.class),
                (what, error) -> {},
                Clock.systemUTC());
        actions.run(ANA, List.of(new Action.Bonus("strength", 1, Duration.ZERO)));
        actions.status(ANA, new Action.Bonus("weakness", 1, Duration.ofHours(1)));
        actions.restore(ANA);
        actions.dispel(ANA);
        actions.tick();

        AfflictionService afflictions = new AfflictionService(
                TestTables.fresh(),
                memory(Affliction.State.EMPTY),
                watched(PowersApi.class),
                (player, done) -> Locks.note(broken, "actions"),
                notices,
                Clock.systemUTC());
        afflictions.register(
                "demo",
                0,
                new Affliction(
                        "venom",
                        "Venom",
                        List.of(new Affliction.Stage(
                                "Sick", Duration.ZERO, "Sick.", List.of(), List.of(new Action.Xp(1)), false))));
        afflictions.load(ANA);
        afflictions.afflict(ANA, "venom");
        afflictions.tick();
        afflictions.cure(ANA, "venom");

        AgingService ages = new AgingService(
                TestTables.fresh(),
                memory(Aging.State.EMPTY),
                watched(PowersApi.class),
                watched(PlayerFacts.class),
                watched(PlayerItems.class),
                (player, done) -> Locks.note(broken, "actions"),
                this::signal,
                notices,
                null,
                Path.of("age-overrides.json"),
                null);
        ages.register(
                "demo",
                0,
                new Aging(
                        "age",
                        "Age",
                        Optional.empty(),
                        true,
                        Optional.empty(),
                        List.of(new Aging.Stage("Young", 0, "Young.", List.of(), List.of(new Action.Xp(1)))),
                        List.of()));
        ages.tick(ANA);

        Locks.assertNone(broken);
    }

    @Test
    void metersFormsAndPlaces() {
        EnergyService energies = new EnergyService(
                TestTables.fresh(),
                watched(Energy.class),
                memory(Resource.State.EMPTY),
                (player, resource) -> true,
                (player, resource) -> false,
                Clock.systemUTC());
        energies.register("demo", 0, new Resource("rage", "Rage", 1, 0));
        PowersApi powers = watched(PowersApi.class);
        MeterService meters = new MeterService(
                TestTables.fresh(),
                energies,
                powers,
                (player, done) -> Locks.note(broken, "actions"),
                notices,
                Clock.systemUTC());
        meters.register(
                "demo",
                0,
                new Meter(
                        "rage",
                        Map.of("hit", 1.0),
                        0,
                        Duration.ZERO,
                        List.of(new Meter.Threshold(0, "Full.", List.of(new Action.Xp(1)), List.of()))));
        meters.onSignal(ANA, "hit", 1);
        meters.load(ANA);
        meters.forget(ANA);
        meters.load(ANA);

        java.time.Instant[] time = {java.time.Instant.EPOCH};
        Clock moving = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return java.time.ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public java.time.Instant instant() {
                return time[0];
            }
        };
        FormService forms = new FormService(TestTables.fresh(), powers, this::signal, moving);
        forms.onSwitch((player, from, to) -> Locks.note(broken, "switched"));
        forms.register(
                "demo",
                0,
                new Form(
                        "wolf",
                        "Wolf",
                        List.of(),
                        Optional.of(Duration.ofMinutes(1)),
                        Duration.ZERO,
                        Optional.empty(),
                        Optional.empty()));
        forms.enter(ANA, "wolf");
        time[0] = time[0].plusSeconds(120);
        forms.tick();
        forms.enter(ANA, "wolf");
        forms.suspend(ANA);
        forms.enter(ANA, "wolf");
        forms.leave(ANA);

        TravelService travel = new TravelService(
                TestTables.fresh(),
                memory(Waypoint.State.EMPTY),
                watched(Traveller.class),
                watched(Energy.class),
                this::signal,
                notices);
        travel.register(new Waypoint("town", "Town", "", 0, 0, 0, Optional.empty(), false));
        travel.discover(ANA, "town");

        Locks.assertNone(broken);
    }

    @Test
    void standingsTheShopAndConstructs() {
        StandingService standings = new StandingService(TestTables.fresh(), memory(Standing.State.EMPTY));
        standings.register("demo", 0, new Standing("fame", "Fame", 0, 10, List.of()));
        standings.onChange((player, standing, by) -> Locks.note(broken, "changed"));
        standings.add(ANA, "fame", 1);

        ShopService shop =
                new ShopService(TestTables.fresh(), watched(Energy.class), (player, done) -> {}, this::signal);
        shop.register("demo", 0, new Offer("sword", "Sword", new Cost("mana", 1), List.of()));
        shop.buy(ANA, "sword");

        ConstructService constructs =
                new ConstructService(memory(Blueprint.State.EMPTY), watched(ConstructWorld.class));
        constructs.save(ANA, "hut", 2);

        Locks.assertNone(broken);
    }
}
