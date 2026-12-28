package net.ofatech.helixcore.application.need;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.need.Affliction;
import net.ofatech.helixcore.domain.model.need.Air;
import net.ofatech.helixcore.domain.model.need.Breath;
import net.ofatech.helixcore.domain.model.need.Cycle;
import net.ofatech.helixcore.domain.model.need.Need;
import net.ofatech.helixcore.domain.model.need.Weakness;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** Hunger that only food fills, and air that must fit the body, for the races that have them. */
class NeedServiceTest {

    private static final PlayerId HUMAN = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId VAMPIRE = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));

    private final Set<String> humanHas = new HashSet<>(Set.of("food"));
    private final Map<String, List<Contribution>> carried = new HashMap<>();
    private final List<String> warned = new ArrayList<>();
    private final List<Action> ran = new ArrayList<>();
    private boolean humanBreathes = true;
    private String weakTo = "";
    private String near = "";
    private int zone = -1;

    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("energies")) {
                    return args[0].equals(HUMAN) ? Set.copyOf(humanHas) : Set.of();
                }
                if (method.getName().equals("trait")) {
                    if (args[0].equals(HUMAN) && weakTo.contains((String) args[1])) {
                        return 1.0;
                    }
                    return args[0].equals(HUMAN) && humanBreathes && args[1].equals("needs-oxygen") ? 1.0 : 0.0;
                }
                if (method.getName().equals("set")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    carried.put(args[0] + " " + args[1], gives);
                }
                return null;
            });

    private final EnergyService energies = new EnergyService(
            TestTables.fresh(),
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
            new StateStore<>() {
                private final Map<PlayerId, Resource.State> saved = new HashMap<>();

                @Override
                public Resource.State load(PlayerId player) {
                    return saved.getOrDefault(player, Resource.State.EMPTY);
                }

                @Override
                public void save(PlayerId player, Resource.State state) {
                    saved.put(player, state);
                }
            },
            (player, energy) -> powers.energies(player).contains(energy),
            (player, energy) -> false,
            Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneOffset.UTC));

    private final NeedService needs = new NeedService(
            TestTables.fresh(),
            energies,
            powers,
            new PlayerFacts() {
                @Override
                public boolean inSunlight(PlayerId player) {
                    return false;
                }

                @Override
                public double healthFraction(PlayerId player) {
                    return 1;
                }

                @Override
                public boolean night(PlayerId player) {
                    return false;
                }

                @Override
                public int zone(PlayerId player) {
                    return zone;
                }

                @Override
                public boolean blockNear(PlayerId player, String blockId, int radius) {
                    return near.equals("block " + blockId + " " + radius);
                }

                @Override
                public boolean itemNear(PlayerId player, String itemId, double radius) {
                    return near.equals("item " + itemId + " " + radius);
                }
            },
            (player, actions) -> ran.addAll(actions),
            (player, title, body) -> warned.add(title + ": " + body));

    @Test
    void hungerDrainsOnlyForTheRaceThatHasItAndAnEmptyStomachHurtsUntilFed() {
        energies.register(new Resource("food", "Food", 3, 0));
        Action hurt = new Action.Damage(Action.Target.SELF, 0, 1);
        needs.register(Need.consumed("food", 1)
                .withWarning("You are starving.")
                .withWhileEmpty(List.of(hurt))
                .withPenalties(List.of(new TraitBonus("speed", -0.2))));
        needs.load(HUMAN);
        needs.load(VAMPIRE);

        needs.tick();
        needs.tick();
        assertThat(energies.available(HUMAN, "food")).isEqualTo(1);
        assertThat(warned).isEmpty();
        assertThat(carried).as("a vampire has no stomach to empty").isEmpty();

        needs.tick();
        needs.tick();
        assertThat(warned).as("told once, not every second").containsExactly("Food: You are starving.");
        assertThat(ran).containsExactly(hurt, hurt);
        assertThat(carried.get(HUMAN + " need:food")).containsExactly(new TraitBonus("speed", -0.2));

        energies.add(HUMAN, "food", 3);
        needs.tick();
        assertThat(carried.get(HUMAN + " need:food"))
                .as("fed: the penalty is lifted")
                .isEmpty();
        assertThat(ran).hasSize(2);
    }

    @Test
    void aWeaknessWhoseConditionThrowsCostsNeitherTheOtherWeaknessNorTheNextPlayer() {
        Action burn = new Action.Damage(Action.Target.SELF, 0, 2);
        needs.register(new Weakness(
                "broken",
                "Broken",
                (player, facts) -> {
                    throw new IllegalStateException("broken condition");
                },
                "",
                List.of(),
                List.of()));
        needs.register(new Weakness("sunburn", "Sunlight", (player, facts) -> true, "", List.of(burn), List.of()));
        needs.load(HUMAN);
        needs.load(VAMPIRE);
        weakTo = "broken sunburn";

        List<PlayerId> asked = new ArrayList<>();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> needs.tick((player, work) -> {
                    asked.add(player);
                    work.run();
                }))
                .hasMessage("broken condition");
        assertThat(asked).containsExactlyInAnyOrder(HUMAN, VAMPIRE);
        assertThat(ran).containsExactly(burn);
    }

    @Test
    void aWeaknessHarmsOnlyWhileExposedAndOnlyTheBodiesThatHaveIt() {
        Action burn = new Action.Damage(Action.Target.SELF, 0, 2);
        needs.register(new Weakness(
                "sunburn",
                "Sunlight",
                (player, facts) -> facts.zone(player) == 3,
                "The sun burns you.",
                List.of(burn),
                List.of(new TraitBonus("strength", -0.5))));
        needs.load(HUMAN);
        needs.load(VAMPIRE);

        zone = 3;
        needs.tick();
        assertThat(ran).as("nobody has the weakness yet").isEmpty();

        weakTo = "sunburn";
        needs.tick();
        needs.tick();
        assertThat(ran).as("it harms every second of exposure").containsExactly(burn, burn);
        assertThat(warned).as("told once").containsExactly("Sunlight: The sun burns you.");
        assertThat(carried.get(HUMAN + " weakness:sunburn")).containsExactly(new TraitBonus("strength", -0.5));
        assertThat(carried).doesNotContainKey(VAMPIRE + " weakness:sunburn");

        zone = -1;
        needs.tick();
        assertThat(carried.get(HUMAN + " weakness:sunburn"))
                .as("in the shade it stops")
                .isEmpty();
        assertThat(ran).hasSize(2);

        // Kryptonite: a rock in the ground, or the same stuff in anybody's bag nearby.
        Action sap = new Action.Damage(Action.Target.SELF, 0, 1);
        needs.register(new Weakness(
                "kryptonite",
                "Kryptonite",
                GeneTrigger.Condition.nearBlock("Ore_Kryptonite", 5)
                        .or(GeneTrigger.Condition.nearItem("Kryptonite_Shard", 6)),
                "Kryptonite is near.",
                List.of(sap),
                List.of()));
        weakTo = "kryptonite";
        needs.tick();
        assertThat(ran).as("nothing of it is near").hasSize(2);
        near = "block Ore_Kryptonite 5";
        needs.tick();
        near = "item Kryptonite_Shard 6.0";
        needs.tick();
        near = "";
        needs.tick();
        assertThat(ran).containsExactly(burn, burn, sap, sap);
        assertThat(warned).containsExactly("Sunlight: The sun burns you.", "Kryptonite: Kryptonite is near.");
    }

    @Test
    void aZoneNobodyListedHasTheAirItWasGivenForTheEarth() {
        needs.register(new Breath("needs-oxygen", "oxygen", 0.16, 0.5, "You cannot breathe here."));
        needs.load(HUMAN);
        needs.earth(new Air(Map.of("oxygen", 0.1)));

        needs.tick();
        needs.tick();

        assertThat(needs.choking(HUMAN)).isTrue();
    }

    @Test
    void aBodyChokesWhereTheAirDoesNotFitItAndOnlyIfItBreathes() {
        needs.register(new Breath("needs-oxygen", "oxygen", 0.16, 0.5, "You cannot breathe here."));
        needs.air(7, new Air(Map.of("carbon-dioxide", 0.95, "nitrogen", 0.03)));
        needs.load(HUMAN);
        needs.load(VAMPIRE);

        needs.tick();
        assertThat(needs.choking(HUMAN)).as("Earth's air is enough").isFalse();

        zone = 7;
        needs.tick();
        needs.tick();
        assertThat(needs.choking(HUMAN)).isTrue();
        assertThat(needs.choking(VAMPIRE))
                .as("a body that does not breathe cannot choke")
                .isFalse();
        assertThat(warned).as("told once, on walking in").containsExactly("Air: You cannot breathe here.");

        zone = -1;
        needs.tick();
        assertThat(needs.choking(HUMAN)).isFalse();

        zone = 7;
        humanBreathes = false;
        needs.tick();
        assertThat(needs.choking(HUMAN))
                .as("the gene is gone, and the need with it")
                .isFalse();
    }

    @Test
    void anAfflictionWorsensByStagesUntilCuredAndACycleNamesItsDays() {
        Instant[] now = {Instant.parse("2026-11-29T12:00:00Z")};
        Clock clock = new Clock() {
            @Override
            public Instant instant() {
                return now[0];
            }

            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }
        };
        Map<PlayerId, Affliction.State> saved = new HashMap<>();
        AfflictionService afflictions = new AfflictionService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public Affliction.State load(PlayerId player) {
                        return saved.getOrDefault(player, Affliction.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Affliction.State state) {
                        saved.put(player, state);
                    }
                },
                powers,
                (player, actions) -> ran.addAll(actions),
                (player, title, body) -> warned.add(title + ": " + body),
                clock);
        Action kill = new Action.Damage(Action.Target.SELF, 0, 999);
        afflictions.register(new Affliction(
                "venom",
                "Venom",
                List.of(
                        new Affliction.Stage("Bitten", Duration.ZERO, "You were bitten.", List.of(), List.of(), false),
                        new Affliction.Stage(
                                "Sick",
                                Duration.ofMinutes(5),
                                "The venom spreads.",
                                List.of(new TraitBonus("speed", -0.3)),
                                List.of(),
                                false),
                        new Affliction.Stage("Dying", Duration.ofMinutes(10), "", List.of(), List.of(kill), true))));
        afflictions.load(HUMAN);

        assertThat(afflictions.afflict(HUMAN, "venom")).isTrue();
        assertThat(afflictions.afflict(HUMAN, "venom")).as("caught once").isFalse();
        assertThat(warned).containsExactly("Venom: You were bitten.");

        now[0] = now[0].plus(Duration.ofMinutes(6));
        afflictions.tick();
        afflictions.tick();
        assertThat(warned).as("each stage is entered once").hasSize(2);
        assertThat(afflictions.stage(HUMAN, "venom").map(Affliction.Stage::name))
                .contains("Sick");
        assertThat(carried.get(HUMAN + " affliction:venom")).containsExactly(new TraitBonus("speed", -0.3));

        assertThat(afflictions.cure(HUMAN, "venom")).isTrue();
        assertThat(carried.get(HUMAN + " affliction:venom")).isEmpty();
        assertThat(afflictions.stage(HUMAN, "venom")).isEmpty();

        afflictions.afflict(HUMAN, "venom");
        afflictions.forget(HUMAN);
        now[0] = now[0].plus(Duration.ofMinutes(11));
        afflictions.load(HUMAN);
        assertThat(ran)
                .as("it went on while the player was away, and the last stage ends it")
                .containsExactly(kill);
        assertThat(afflictions.stage(HUMAN, "venom")).isEmpty();

        Cycle moon =
                new Cycle("moon", "Moon", 16, List.of(new Cycle.Phase("Full", 8, 8), new Cycle.Phase("New", 0, 0)));
        assertThat(moon.phase(8).map(Cycle.Phase::name)).contains("Full");
        assertThat(moon.phase(24).map(Cycle.Phase::name)).as("it repeats").contains("Full");
        assertThat(moon.phase(3)).isEmpty();
    }

    @Test
    void waterBreathingWorksOnlyInAFluidAndChokingOnlyWhereTheGameLetThemBreathe() {
        assertThat(NeedService.breathes(false, true, true, false))
                .as("gills under water")
                .isTrue();
        assertThat(NeedService.breathes(false, false, true, false))
                .as("gills out of water change nothing")
                .isFalse();
        assertThat(NeedService.breathes(false, true, false, false))
                .as("under water without gills")
                .isFalse();
        assertThat(NeedService.breathes(true, false, false, true))
                .as("air that does not fit")
                .isFalse();
        assertThat(NeedService.breathes(false, false, false, false)).isFalse();
        assertThat(NeedService.breathes(true, false, false, false)).isTrue();
        assertThat(NeedService.breathes(true, true, true, true))
                .as("gills beat the air above the water")
                .isTrue();
    }
}
