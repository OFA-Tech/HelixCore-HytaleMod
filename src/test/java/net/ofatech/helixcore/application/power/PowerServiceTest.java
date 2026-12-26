package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant;
import net.ofatech.helixcore.domain.model.power.Contribution.EnergyAccess;
import net.ofatech.helixcore.domain.model.power.Contribution.Look;
import net.ofatech.helixcore.domain.model.power.Contribution.SpeciesTag;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PowerServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final List<String> log = new ArrayList<>();
    private final Map<PlayerId, PlayerAbilities> saved = new HashMap<>();
    private final AbilityService abilities = new AbilityService(
            TestTables.fresh(),
            new AbilityStore() {
                @Override
                public PlayerAbilities load(PlayerId player) {
                    return saved.getOrDefault(player, PlayerAbilities.EMPTY);
                }

                @Override
                public void save(PlayerId player, PlayerAbilities value) {
                    saved.put(player, value);
                }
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
    private final List<Map<String, Double>> applied = new ArrayList<>();
    private final PowerService powers =
            new PowerService(TestTables.fresh(), abilities, (player, values) -> applied.add(values));

    @BeforeEach
    void register() {
        abilities.register(new Ability("demo:mist", Activation.TOGGLE) {
            @Override
            public void onUse(PlayerId player, AbilityUse use) {
                log.add("mist " + use.kind());
            }
        });
        abilities.register(new Ability("demo:bite", Activation.PRESS) {});
        powers.register(new Trait("demo:health", Trait.Stacking.ADD, 0));
        powers.register(new Trait("demo:speed", Trait.Stacking.MULTIPLY, 1));
        powers.register(new Trait("demo:flight", Trait.Stacking.MAX, 0));
    }

    @Test
    void aTrailLastsAsLongAsItsSourceAndAConstructKnowsItsShape() {
        assertThat(powers.trailing()).isEmpty();
        powers.set(ANA, "suit", List.of(new Contribution.Trail("Spark_Trail"), new Contribution.Trail("Glow")));
        assertThat(powers.trailing().get(ANA)).containsExactlyInAnyOrder("Spark_Trail", "Glow");
        powers.set(ANA, "suit", List.of());
        assertThat(powers.trailing()).as("the suit came off").isEmpty();

        // Facing +x: a wall two blocks ahead, three wide (to the sides, along z) and three high.
        Action.Construct wall =
                new Action.Construct(Action.Shape.WALL, "Rock_Stone", 3, java.time.Duration.ofSeconds(10));
        assertThat(wall.cells(1, 0)).hasSize(9).allSatisfy(cell -> {
            assertThat(cell[0]).isEqualTo(2);
            assertThat(cell[1]).isBetween(0, 2);
            assertThat(cell[2]).isBetween(-1, 1);
        });
        // A dome is hollow and leaves the player's own block free.
        Action.Construct dome =
                new Action.Construct(Action.Shape.DOME, "Rock_Stone", 3, java.time.Duration.ofSeconds(10));
        assertThat(dome.cells(1, 0))
                .isNotEmpty()
                .noneMatch(cell -> cell[0] == 0 && cell[1] == 0 && cell[2] == 0)
                .allMatch(cell -> cell[1] >= 0);
        // A bridge leads the way the player faces, at foot level.
        Action.Construct bridge =
                new Action.Construct(Action.Shape.BRIDGE, "Rock_Stone", 2, java.time.Duration.ofSeconds(10));
        assertThat(bridge.cells(0, -1)).hasSize(12).allMatch(cell -> cell[1] == -1 && cell[2] < 0);
        // Too large and too long are brought back into range.
        Action.Construct huge =
                new Action.Construct(Action.Shape.PILLAR, "Rock_Stone", 99, java.time.Duration.ofHours(5));
        assertThat(huge.size()).isEqualTo(Action.Construct.LARGEST);
        assertThat(huge.lasts()).isEqualTo(Action.Construct.LONGEST);
    }

    @Test
    void aTreeIsResetForItsPointsAndAStandingBetweenTwoRanksKeepsTheLowerOne() {
        var tree = new net.ofatech.helixcore.domain.model.progress.SkillTree(
                "path",
                "Path",
                java.util.List.of(
                        new net.ofatech.helixcore.domain.model.progress.SkillTree.Node(
                                        "a", "A", 2, java.util.Set.of(), java.util.List.of())
                                .withRanks(2),
                        new net.ofatech.helixcore.domain.model.progress.SkillTree.Node(
                                "b", "B", 3, java.util.Set.of("a"), java.util.List.of())));
        var state = new net.ofatech.helixcore.domain.model.progress.SkillTree.State(
                10, java.util.Set.of("other:x"), java.util.Set.of("path:b"));
        state = tree.buy("a", state).value();
        state = tree.buy("a", state).value();
        state = tree.buy("b", state).value();
        assertThat(state.points()).isEqualTo(3);

        var reset = tree.reset(state);
        assertThat(reset.points()).isEqualTo(10);
        assertThat(reset.bought()).as("another tree is untouched").containsExactly("other:x");
        assertThat(reset.revealed()).containsExactly("path:b");

        var karma = new net.ofatech.helixcore.domain.model.progress.Standing(
                "karma",
                "Karma",
                0,
                100,
                java.util.List.of(
                        new net.ofatech.helixcore.domain.model.progress.Standing.Rank("Low", 0, 49),
                        new net.ofatech.helixcore.domain.model.progress.Standing.Rank("High", 50, 100)));
        assertThat(karma.rank(49.5).orElseThrow().name()).isEqualTo("Low");
        assertThat(karma.rank(50).orElseThrow().name()).isEqualTo("High");
    }

    @Test
    void aComboUnderWayIsFoundUntilItsNextStepIsTooLate() {
        var step = (java.util.function.Function<String, net.ofatech.helixcore.domain.model.combo.ComboStep>)
                input -> new net.ofatech.helixcore.domain.model.combo.ComboStep(
                        input, java.time.Duration.ofSeconds(2), java.util.Optional.empty());
        var combo = new net.ofatech.helixcore.domain.model.combo.Combo(
                "one-two-three",
                java.util.List.of(step.apply("jab"), step.apply("jab"), step.apply("kick")),
                "finisher");
        java.time.Instant t = java.time.Instant.parse("2026-11-30T10:00:00Z");
        var jab = new net.ofatech.helixcore.domain.model.combo.InputRecord("jab", t);
        var jab2 = new net.ofatech.helixcore.domain.model.combo.InputRecord("jab", t.plusSeconds(1));
        var matcher = net.ofatech.helixcore.domain.model.combo.ComboMatcher.class;

        var one = net.ofatech.helixcore.domain.model.combo.ComboMatcher.progress(
                java.util.List.of(jab), java.util.List.of(combo), t.plusMillis(500));
        assertThat(one.orElseThrow().done()).isEqualTo(1);
        assertThat(one.orElseThrow().left()).isEqualTo(java.time.Duration.ofMillis(1500));

        var two = net.ofatech.helixcore.domain.model.combo.ComboMatcher.progress(
                java.util.List.of(jab, jab2), java.util.List.of(combo), t.plusSeconds(2));
        assertThat(two.orElseThrow().done()).as("the longest run counts").isEqualTo(2);

        assertThat(net.ofatech.helixcore.domain.model.combo.ComboMatcher.progress(
                        java.util.List.of(jab), java.util.List.of(combo), t.plusSeconds(3)))
                .as("too late for the next step")
                .isEmpty();
        assertThat(net.ofatech.helixcore.domain.model.combo.ComboMatcher.progress(
                        java.util.List.of(new net.ofatech.helixcore.domain.model.combo.InputRecord("kick", t)),
                        java.util.List.of(combo),
                        t))
                .as("a kick starts nothing")
                .isEmpty();
        assertThat(matcher).isNotNull();
    }

    @Test
    void aFlagOfTheServerIsKeptTellsWhenItIsRaisedAndMeetsARequirement() {
        java.util.Set<String> saved = new java.util.TreeSet<>(java.util.List.of("old"));
        java.util.List<String> raised = new java.util.ArrayList<>();
        var store = new net.ofatech.helixcore.domain.ports.FlagStore() {
            @Override
            public java.util.Set<String> load() {
                return saved;
            }

            @Override
            public void save(java.util.Set<String> flags) {
                saved.clear();
                saved.addAll(flags);
            }
        };
        var flags = new net.ofatech.helixcore.application.progress.FlagService(store);
        flags.onRaised(raised::add);

        assertThat(flags.has("old")).as("kept from the last run").isTrue();
        assertThat(flags.set("floor-1", true)).isTrue();
        assertThat(flags.set("floor-1", true)).as("already set").isFalse();
        assertThat(flags.set("old", false)).isTrue();
        assertThat(raised).as("only a flag going up is news").containsExactly("floor-1");
        assertThat(saved).containsExactly("floor-1");

        var need = new net.ofatech.helixcore.domain.model.progress.Requirement.WorldFlag("floor-1", "Floor 1 cleared");
        assertThat(need.unmet(net.ofatech.helixcore.domain.model.progress.Requirement.Facts.NONE))
                .contains("Requires Floor 1 cleared");
    }

    @Test
    void marksBelongToWhoPlacedThemStackToAMaximumFadeAndAreSpentWhole() {
        net.ofatech.helixcore.domain.model.action.Marks<String> marks =
                new net.ofatech.helixcore.domain.model.action.Marks<>();

        assertThat(marks.add("ana", "thunder", "wolf", 2, 5, 0, 10_000)).isEqualTo(2);
        assertThat(marks.add("ana", "thunder", "wolf", 4, 5, 1_000, 10_000))
                .as("capped")
                .isEqualTo(5);
        assertThat(marks.count("bo", "thunder", "wolf", 1_000))
                .as("another fighter's marks are their own")
                .isZero();
        assertThat(marks.take("ana", "thunder", "wolf", 2_000)).isEqualTo(5);
        assertThat(marks.take("ana", "thunder", "wolf", 2_000))
                .as("spent whole")
                .isZero();

        marks.add("ana", "thunder", "wolf", 1, 5, 0, 10_000);
        assertThat(marks.count("ana", "thunder", "wolf", 10_000)).as("faded").isZero();
        assertThat(marks.add("ana", "thunder", "wolf", 1, 5, 10_000, 10_000))
                .as("a faded mark starts over")
                .isEqualTo(1);

        marks.add("ana", "thunder", "bear", 1, 5, 10_000, 10_000);
        marks.purge(10_500, "bear"::equals);
        assertThat(marks.count("ana", "thunder", "bear", 10_500))
                .as("the bear is gone")
                .isZero();
        assertThat(marks.count("ana", "thunder", "wolf", 10_500)).isEqualTo(1);
        marks.forget("ana");
        assertThat(marks.count("ana", "thunder", "wolf", 10_500)).isZero();
    }

    @Test
    void whatIsRemovedIsGoneWhateverGivesItUntilTheRemovalIsLifted() {
        powers.set(ANA, "genes", List.of(new TraitBonus("demo:sunburn", 1), new TraitBonus("demo:health", 10)));
        powers.set(ANA, "skills", List.of(new TraitBonus("demo:sunburn", 2)));

        powers.suppress(ANA, "species", java.util.Set.of("demo:sunburn"));
        assertThat(powers.trait(ANA, "demo:sunburn")).as("from every source").isZero();
        assertThat(powers.trait(ANA, "demo:health")).as("the rest stays").isEqualTo(10);

        powers.suppress(ANA, "species", java.util.Set.of());
        assertThat(powers.trait(ANA, "demo:sunburn"))
                .as("back when the removal is lifted")
                .isGreaterThan(0);
    }

    @Test
    void aSourceDeniesAnEnergyUntilItIsGone() {
        powers.set(
                ANA, "curse", List.of(new net.ofatech.helixcore.domain.model.power.Contribution.EnergyDenied("mana")));
        assertThat(powers.deniedEnergies(ANA)).containsExactly("mana");

        powers.set(ANA, "curse", List.of());
        assertThat(powers.deniedEnergies(ANA)).isEmpty();
    }

    @Test
    void whatSourcesGiveAddsUpAndEachSourceIsReplacedAsAWhole() {
        powers.set(ANA, "genes", List.of(new TraitBonus("demo:health", 10), new TraitBonus("demo:speed", 1.2)));
        powers.set(ANA, "skills", List.of(new TraitBonus("demo:health", 5), new TraitBonus("demo:speed", 1.5)));

        assertThat(powers.trait(ANA, "demo:health")).isEqualTo(15);
        assertThat(powers.trait(ANA, "demo:speed")).isCloseTo(1.8, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(powers.trait(ANA, "demo:flight")).isZero();

        powers.set(ANA, "genes", List.of(new TraitBonus("demo:flight", 1)));

        assertThat(powers.traits(ANA))
                .containsEntry("demo:health", 5.0)
                .containsEntry("demo:speed", 1.5)
                .containsEntry("demo:flight", 1.0);
        assertThat(applied.getLast()).isEqualTo(powers.traits(ANA));
    }

    @Test
    void aMaxTraitTakesTheLargestOfItsSources() {
        powers.set(ANA, "genes", List.of(new TraitBonus("demo:flight", 3)));
        powers.set(ANA, "skills", List.of(new TraitBonus("demo:flight", 2)));

        assertThat(powers.trait(ANA, "demo:flight")).isEqualTo(3);
    }

    @Test
    void abilitiesFromASourceAreUsableAndLeaveWithIt() {
        powers.set(ANA, "genes", List.of(new AbilityGrant("demo:mist"), new AbilityGrant("demo:bite")));
        powers.set(ANA, "skills", List.of(new AbilityGrant("demo:bite")));
        abilities.setSlot(ANA, 1, "demo:mist");
        abilities.setSlot(ANA, 2, "demo:bite");
        abilities.use(ANA, "demo:mist");

        powers.set(ANA, "genes", List.of());

        assertThat(abilities.of(ANA).granted()).containsExactly("demo:bite");
        assertThat(abilities.of(ANA).slots()).isEqualTo(Map.of(2, "demo:bite"));
        assertThat(log).containsExactly("mist TOGGLED_ON", "mist TOGGLED_OFF");
        assertThat(saved.get(ANA).granted())
                .as("sourced abilities are never saved as direct grants")
                .isEmpty();
    }

    @Test
    void tagsEnergiesAndLooksAreReadFromEverySource() {
        powers.set(
                ANA, "genes", List.of(new SpeciesTag("vampire"), new EnergyAccess("blood"), new Look("eyes", "red")));
        powers.set(ANA, "rite", List.of(new SpeciesTag("werewolf"), new Look("eyes", "gold")));

        assertThat(powers.speciesTags(ANA)).containsExactlyInAnyOrder("vampire", "werewolf");
        assertThat(powers.energies(ANA)).containsExactly("blood");
        assertThat(powers.looks(ANA)).isEqualTo(Map.of("eyes", "gold"));
        assertThat(powers.of(ANA)).hasSize(5).hasOnlyElementsOfType(Contribution.class);
    }

    @Test
    void aTraitNobodyRegisteredAddsUpFromZero() {
        powers.set(ANA, "genes", List.of(new TraitBonus("helixcore:resistance-fire", -0.5)));
        powers.set(ANA, "skills", List.of(new TraitBonus("helixcore:resistance-fire", 0.2)));

        assertThat(powers.trait(ANA, "helixcore:resistance-fire"))
                .isCloseTo(-0.3, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(powers.trait(ANA, "helixcore:resistance-ice")).isZero();
    }

    @Test
    void aPlayerWhoLeftHasNothingUntilSourcesSetItAgain() {
        powers.set(ANA, "genes", List.of(new TraitBonus("demo:health", 10)));

        powers.forget(ANA);

        assertThat(powers.trait(ANA, "demo:health")).isZero();
    }

    @Test
    void aTraitsTotalCanBeScaledAndTheFactorsOfSeveralSourcesMultiply() {
        powers.set(
                ANA, "genes", List.of(new Contribution.TraitBonus("fury", 4), new Contribution.TraitBonus("fangs", 4)));
        powers.scale(ANA, "species", Map.of("*", 0.5, "fury", 3.0));
        assertThat(powers.trait(ANA, "fury")).isEqualTo(12.0);
        assertThat(powers.trait(ANA, "fangs")).as("every trait not named").isEqualTo(2.0);
        powers.scale(ANA, "curse", Map.of("fury", 0.5));
        assertThat(powers.trait(ANA, "fury")).isEqualTo(6.0);
        powers.scale(ANA, "species", Map.of());
        powers.scale(ANA, "curse", Map.of());
        assertThat(powers.trait(ANA, "fangs")).isEqualTo(4.0);
    }

    @Test
    void removingAnIdNeverTakesASpeciesTagAway() {
        powers.set(ANA, "genes", List.of(new Contribution.SpeciesTag("wolf"), new Contribution.TraitBonus("wolf", 1)));
        powers.suppress(ANA, "species", java.util.Set.of("wolf"));
        assertThat(powers.speciesTags(ANA))
                .as("or a mix removing its own blood would unmake itself")
                .contains("wolf");
        assertThat(powers.trait(ANA, "wolf"))
                .as("the trait of that id is removed")
                .isZero();
    }

    @Test
    void oneListenerThatFailsDoesNotStopTheOthers() {
        List<PlayerId> heard = new ArrayList<>();
        powers.onChange(player -> {
            throw new IllegalStateException("a mod");
        });
        powers.onChange(heard::add);

        powers.set(ANA, "demo:gift", List.of());

        assertThat(heard).containsExactly(ANA);
    }
}
