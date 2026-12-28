package net.ofatech.helixcore.application.genetics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.hud.RacePick;
import net.ofatech.helixcore.application.power.HitTraits;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.genetics.BodyForm;
import net.ofatech.helixcore.domain.model.genetics.Gene;
import net.ofatech.helixcore.domain.model.genetics.Gene.Allele;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Genome;
import net.ofatech.helixcore.domain.model.genetics.Genome.Pair;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.Race.Fixed;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant;
import net.ofatech.helixcore.domain.model.power.Contribution.SpeciesTag;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.infrastructure.persistence.JsonGeneticsStore;
import net.ofatech.helixcore.infrastructure.persistence.PlayerValues;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GeneticsServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));

    private final TestClock clock = new TestClock();
    private final PlayerValues playerData = new TestSaves().players();
    private AbilityService abilities;

    private boolean sunlight;
    private final PlayerFacts facts = new PlayerFacts() {
        @Override
        public boolean inSunlight(PlayerId player) {
            return sunlight;
        }

        @Override
        public double healthFraction(PlayerId player) {
            return 1;
        }

        @Override
        public boolean night(PlayerId player) {
            return !sunlight;
        }
    };
    private PowerService powers;
    private GeneticsService genetics;

    @BeforeEach
    void start() {
        abilities = new AbilityService(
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
                clock);
        powers = new PowerService(TestTables.fresh(), abilities, (player, values) -> {});
        powers.register(new Trait("demo:strength", Trait.Stacking.ADD, 0));
        genetics = new GeneticsService(
                TestTables.fresh(), new JsonGeneticsStore(playerData), powers, facts, new Random(5), clock);
        genetics.register(Gene.of(
                "demo:vampirism",
                new Allele(
                        "vampire",
                        1,
                        List.of(
                                new SpeciesTag("vampire"),
                                new AbilityGrant("demo:bite"),
                                new TraitBonus("demo:strength", 4))),
                new Allele("none", 0, List.of())));
        genetics.register(Gene.of(
                        "demo:lycanthropy",
                        new Allele("wolf", 1, List.of(new SpeciesTag("werewolf"), new AbilityGrant("demo:howl"))),
                        new Allele("none", 0, List.of()))
                .startingDormant());
        genetics.register(new Species("demo:vampire", "Vampire", Set.of("vampire")));
        genetics.register(new Species("demo:hybrid", "Hybrid", Set.of("vampire", "werewolf")));
        genetics.register(new Race(
                "demo:vampire",
                "Vampire",
                Map.of(
                        "demo:vampirism", new Race.Fixed("vampire", "vampire"),
                        "demo:lycanthropy", new Race.Fixed("wolf", "none"))));
        genetics.register(new Race("demo:human", "Human", Map.of("demo:vampirism", new Race.Fixed("none", "none"))));
    }

    private final Map<PlayerId, String> inHand = new java.util.HashMap<>();
    private final java.util.List<String> taken = new java.util.ArrayList<>();
    private final java.util.List<java.util.function.BooleanSupplier> pages = new java.util.ArrayList<>();
    private boolean has = true;

    private void resetItems() {
        genetics.raceResetItem("Scroll_Of_Rebirth");
        genetics.resets(
                player -> java.util.Optional.ofNullable(inHand.get(player)),
                (player, item) -> has && taken.add(item),
                (player, pay) -> pages.add(pay));
        inHand.put(ANA, "scroll_of_rebirth");
    }

    @Test
    void aCampOfARaceLearnsAsFastAsTheRacesSureGenesSay() {
        powers.register(new Trait("helixcore:training-gain", Trait.Stacking.MULTIPLY, 1));
        genetics.register(new Gene(
                "mind",
                List.of(new Allele("keen", 1, List.of(new TraitBonus("helixcore:training-gain", 1.5)))),
                false,
                Expression.ACTIVE));
        genetics.register(new Race("sage", "Sage", Map.of("mind", new Race.Fixed("keen", "keen"))));
        var looks = net.ofatech.helixcore.application.tribe.CampLooks.trork(List::of);
        looks.aptitudes(race -> genetics.gifts(race, Map.of()), powers::combined);

        assertThat(looks.speed("sage", 0)).isEqualTo(1.5);
        assertThat(looks.speed("nobody", 0)).isEqualTo(1);

        genetics.register(new Species(
                "demo:slow", "Slow", Set.of("slow"), List.of(), List.of(), Map.of("helixcore:training-gain", 0.5)));
        genetics.register(new Gene(
                "kin", List.of(new Allele("slow", 1, List.of(new SpeciesTag("slow")))), false, Expression.ACTIVE));
        genetics.register(new Race(
                "sloth",
                "Sloth",
                Map.of("mind", new Race.Fixed("keen", "keen"), "kin", new Race.Fixed("slow", "slow"))));
        assertThat(looks.speed("sloth", 0)).isEqualTo(0.75);
    }

    @Test
    void theResetItemOpensThePageAndIsNotTakenForLooking() {
        resetItems();
        genetics.assign(ANA, "demo:vampire", Map.of());

        assertThat(genetics.useReset(ANA))
                .hasValueSatisfying(done -> assertThat(done.isSuccess()).isTrue());

        assertThat(pages).hasSize(1);
        assertThat(taken).isEmpty();
        assertThat(genetics.of(ANA).race()).contains("demo:vampire");
        inHand.put(ANA, "Stick");
        assertThat(genetics.useReset(ANA)).isEmpty();
        assertThat(pages).hasSize(1);
    }

    @Test
    void theItemIsUsedUpOnlyWhenTheResetWorked() {
        resetItems();
        genetics.assign(ANA, "demo:vampire", Map.of());
        genetics.useReset(ANA);

        assertThat(genetics.reset(ANA, List.of("demo:nope"), Map.of(), pages.getFirst())
                        .error()
                        .code())
                .isEqualTo("Genetics.UnknownRace");
        assertThat(taken).isEmpty();
        has = false;
        assertThat(genetics.reset(ANA, List.of("demo:human"), Map.of(), pages.getFirst())
                        .error()
                        .code())
                .isEqualTo("Genetics.ResetItemGone");
        assertThat(genetics.of(ANA).race()).contains("demo:vampire");
        has = true;
        assertThat(genetics.reset(ANA, List.of("demo:human"), Map.of(), pages.getFirst())
                        .isSuccess())
                .isTrue();

        assertThat(taken).containsExactly("scroll_of_rebirth");
        assertThat(genetics.of(ANA).race()).contains("demo:human");
        assertThat(genetics.of(ANA).genome().pairs()).containsOnlyKeys("demo:vampirism");
    }

    @Test
    void aResetDropsWhatTheOldGenesHadAndKeepsTheSire() {
        resetItems();
        genetics.assign(BO, "demo:vampire", Map.of());
        genetics.transmit(BO, ANA, List.of("demo:vampirism"));
        genetics.reveal(ANA, "demo:lycanthropy");
        genetics.express(ANA, "demo:lycanthropy", Gene.Expression.ACTIVE);
        assertThat(genetics.sire(ANA)).contains(BO);

        genetics.reset(ANA, List.of("demo:human"), Map.of(), () -> true);

        assertThat(genetics.sire(ANA)).contains(BO);
        assertThat(genetics.of(ANA).revealed()).isEmpty();
        assertThat(genetics.of(ANA).expression()).isEmpty();
        assertThat(genetics.of(ANA).originals()).isEmpty();
    }

    @Test
    void aCharacterWithNoDnaHasNothingToResetAndLosesNothing() {
        resetItems();

        assertThat(genetics.offerReset(ANA).error().code()).isEqualTo("Genetics.NoDna");
        assertThat(genetics.reset(ANA, List.of("demo:human"), Map.of(), () -> taken.add("x"))
                        .error()
                        .code())
                .isEqualTo("Genetics.NoDna");
        assertThat(pages).isEmpty();
        assertThat(taken).isEmpty();
    }

    @Test
    void aRaceAlsoShowsWhatItsSpeciesIsSureToAdd() {
        genetics.register(new Species(
                "demo:elder",
                "Elder",
                Set.of("vampire"),
                List.of(new AbilityGrant("demo:mist"), new TraitBonus("demo:strength", 1), new SpeciesTag("old")),
                List.of(),
                Map.of("demo:strength", 2.0)));
        genetics.register(
                new Species("demo:ancient", "Ancient", Set.of("old"), List.of(new AbilityGrant("demo:dread"))));
        genetics.register(Gene.of("demo:sleeper", new Allele("on", 1, List.of(new SpeciesTag("secret"))))
                .startingDormant());
        genetics.register(
                new Species("demo:hidden", "Hidden", Set.of("secret"), List.of(new AbilityGrant("demo:whisper"))));
        genetics.register(
                "demo",
                0,
                new Race(
                        "demo:night",
                        "Night",
                        Map.of(
                                "demo:vampirism", new Race.Fixed("vampire", "vampire"),
                                "demo:sleeper", new Race.Fixed("on", "on"))));

        var gifts = genetics.gifts("demo:night", Map.of());
        assertThat(gifts.gives())
                .contains(
                        new AbilityGrant("demo:mist"),
                        new TraitBonus("demo:strength", 1),
                        new AbilityGrant("demo:dread"))
                .doesNotContain(new AbilityGrant("demo:whisper"));
        assertThat(gifts.scales()).containsExactly(Map.entry("demo:strength", 2.0));
        assertThat(gifts.chance()).isFalse();
    }

    @Test
    void whatASpeciesLeftToChanceCouldTakeOrScaleIsNotPromised() {
        genetics.register(Gene.of(
                "demo:moon",
                new Allele("pale", 1, List.of()),
                new Allele("howl", 0, List.of(new SpeciesTag("werewolf")))));
        genetics.register(new Species(
                "demo:tamed",
                "Tamed",
                Set.of("vampire", "werewolf"),
                List.of(new AbilityGrant("demo:heel")),
                List.of("demo:bite", "vampire"),
                Map.of("demo:strength", 0.5)));
        genetics.register(
                "demo",
                0,
                new Race(
                        "demo:night",
                        "Night",
                        Map.of(
                                "demo:vampirism", new Race.Fixed("vampire", "vampire"),
                                "demo:moon", new Race.Chosen(List.of("pale", "howl")))));

        assertThat(genetics.gifts("demo:night", Map.of()).gives())
                .doesNotContain(
                        new AbilityGrant("demo:bite"),
                        new TraitBonus("demo:strength", 4),
                        new AbilityGrant("demo:heel"));
        assertThat(genetics.gifts("demo:night", Map.of("demo:moon", "pale")).gives())
                .contains(new AbilityGrant("demo:bite"), new TraitBonus("demo:strength", 4));
        var tamed = genetics.gifts("demo:night", Map.of("demo:moon", "howl"));
        assertThat(tamed.gives())
                .as("a species tag is never taken away, as in play")
                .contains(new SpeciesTag("vampire"), new AbilityGrant("demo:heel"), new TraitBonus("demo:strength", 4))
                .doesNotContain(new AbilityGrant("demo:bite"));
        assertThat(tamed.scales()).containsEntry("demo:strength", 0.5);
    }

    @Test
    void aRaceShowsOnlyWhatIsSureAndNeverWhatIsHidden() {
        genetics.register(Gene.of("demo:sleeper", new Allele("on", 1, List.of(new AbilityGrant("demo:secret"))))
                .startingDormant());
        genetics.register(Gene.of(
                "demo:claws",
                new Allele("sharp", 1, List.of(new AbilityGrant("demo:scratch"))),
                new Allele("blunt", 0, List.of(new AbilityGrant("demo:knock"))),
                new Allele("gold", 0, List.of(new AbilityGrant("demo:midas")))));
        genetics.register(Gene.of(
                "demo:luck",
                new Allele("good", 1, List.of(new AbilityGrant("demo:wish"))),
                new Allele("bad", 0, List.of())));
        genetics.register(
                "demo",
                0,
                new Race(
                        "demo:night",
                        "Night",
                        Map.of(
                                "demo:vampirism", new Race.Fixed("none", "vampire"),
                                "demo:sleeper", new Race.Fixed("on", "on"),
                                "demo:claws", new Race.Chosen(List.of("sharp", "blunt")),
                                "demo:luck", new Race.Rolled(Map.of("good", 1, "bad", 1)))));

        var open = genetics.gifts("demo:night", Map.of());
        assertThat(open.gives())
                .containsExactly(
                        new SpeciesTag("vampire"), new AbilityGrant("demo:bite"), new TraitBonus("demo:strength", 4));
        assertThat(open.chance()).isTrue();
        assertThat(genetics.gifts("demo:night", Map.of("demo:claws", "blunt")).gives())
                .contains(new AbilityGrant("demo:knock"))
                .doesNotContain(new AbilityGrant("demo:scratch"), new AbilityGrant("demo:secret"));
        assertThat(genetics.gifts("demo:night", Map.of("demo:claws", "gold")).gives())
                .as("not one of the options of this race")
                .doesNotContain(new AbilityGrant("demo:midas"));
    }

    @Test
    void oneWayToFillAGeneIsSureAndAHiddenRollIsNotEvenHinted() {
        genetics.register(Gene.of("demo:sleeper", new Allele("on", 1, List.of()), new Allele("off", 0, List.of()))
                .startingDormant());
        genetics.register(Gene.of("demo:tail", new Allele("long", 1, List.of(new AbilityGrant("demo:swish")))));
        genetics.register(
                "demo",
                0,
                new Race(
                        "demo:plain",
                        "Plain",
                        Map.of(
                                "demo:vampirism", new Race.Rolled(Map.of("vampire", 1)),
                                "demo:sleeper", new Race.Rolled(Map.of("on", 1, "off", 1)),
                                "demo:tail", new Race.Chosen(List.of("long")))));

        var sure = genetics.gifts("demo:plain", Map.of());
        assertThat(sure.gives()).contains(new AbilityGrant("demo:bite"), new AbilityGrant("demo:swish"));
        assertThat(sure.chance()).isFalse();
        assertThat(genetics.gifts("demo:nowhere", Map.of()).gives()).isEmpty();
    }

    @Test
    void pickingARaceGivesWhatItsActiveGenesGiveAndHidesDormantOnes() {
        assertThat(genetics.assign(ANA, "demo:nope", Map.of()).error().code()).isEqualTo("Genetics.UnknownRace");

        genetics.assign(ANA, "demo:vampire", Map.of());

        assertThat(abilities.of(ANA).granted()).containsExactly("demo:bite");
        assertThat(powers.trait(ANA, "demo:strength")).isEqualTo(4);
        assertThat(genetics.species(ANA)).map(Species::name).contains("Vampire");
        assertThat(genetics.visibleGenes(ANA)).containsExactly("demo:vampirism");
        assertThat(genetics.of(ANA).race()).contains("demo:vampire");
    }

    @Test
    void awakeningADormantGeneChangesTheSpeciesWithoutChangingTheDna() {
        genetics.assign(ANA, "demo:vampire", Map.of());
        Genome before = genetics.of(ANA).genome();

        genetics.reveal(ANA, "demo:lycanthropy");
        assertThat(genetics.visibleGenes(ANA)).contains("demo:lycanthropy");
        assertThat(genetics.species(ANA)).map(Species::name).contains("Vampire");

        genetics.express(ANA, "demo:lycanthropy", Expression.ACTIVE);

        assertThat(genetics.species(ANA)).map(Species::name).contains("Hybrid");
        assertThat(abilities.of(ANA).granted()).containsExactlyInAnyOrder("demo:bite", "demo:howl");
        assertThat(genetics.of(ANA).genome()).isEqualTo(before);
        assertThat(genetics.express(ANA, "demo:absent", Expression.ACTIVE)
                        .error()
                        .code())
                .isEqualTo("Genetics.NotCarried");
    }

    @Test
    void radiationSwapsOneAlleleOfACarriedGeneThatAllowsItAndACureRestoresTheFirstPair() {
        genetics.register(Gene.of("demo:open", new Allele("a", 0, List.of()), new Allele("b", 0, List.of()))
                .openToRadiation());
        genetics.register(
                Gene.of("demo:single", new Allele("only", 0, List.of())).openToRadiation());
        genetics.register(Gene.of("demo:absent", new Allele("a", 0, List.of()), new Allele("b", 0, List.of()))
                .openToRadiation());
        genetics.assign(ANA, "demo:vampire", Map.of());
        assertThat(genetics.open(ANA)).isFalse();
        assertThat(genetics.irradiate(ANA)).isEmpty();
        genetics.mutate(ANA, "demo:single", "only", "only");
        assertThat(genetics.open(ANA)).isFalse();
        genetics.mutate(ANA, "demo:open", "a", "a");
        var before = genetics.of(ANA).genome().pairs();

        assertThat(genetics.open(ANA)).isTrue();
        var first = genetics.irradiate(ANA).orElseThrow();

        assertThat(first.gene()).isEqualTo("demo:open");
        assertThat(first.before()).isEqualTo(new Pair("a", "a"));
        assertThat(List.of(first.after().first(), first.after().second())).containsExactlyInAnyOrder("a", "b");
        assertThat(genetics.of(ANA).genome().pairs().get("demo:open")).isEqualTo(first.after());

        genetics.irradiate(ANA).orElseThrow();
        assertThat(new JsonGeneticsStore(playerData).load(ANA).originals())
                .containsExactly(Map.entry("demo:open", new Pair("a", "a")));

        assertThat(genetics.restore(ANA).value()).containsExactly("demo:open");
        assertThat(genetics.of(ANA).genome().pairs()).isEqualTo(before);
        assertThat(genetics.of(ANA).originals()).isEmpty();
        assertThat(genetics.restore(ANA).error().code()).isEqualTo("Genetics.NothingToRestore");
    }

    @Test
    void aNewBodyOwesNothingAndAGeneNoModRegistersIsKeptForLater() {
        var open = genetics.register(
                "my",
                0,
                Gene.of("demo:open", new Allele("a", 0, List.of()), new Allele("b", 0, List.of()))
                        .openToRadiation());
        genetics.mutate(ANA, "demo:open", "a", "a");
        genetics.irradiate(ANA).orElseThrow();
        open.close();

        assertThat(genetics.restore(ANA).isSuccess()).isFalse();
        assertThat(genetics.of(ANA).originals()).containsOnlyKeys("demo:open");

        genetics.adopt(ANA, Genome.EMPTY);
        assertThat(genetics.of(ANA).originals()).isEmpty();
    }

    @Test
    void becomingASpeciesSignalsItOnceAndNeverWhileArriving() {
        genetics.assign(ANA, "demo:vampire", Map.of());
        genetics.settle(ANA);
        genetics.express(ANA, "demo:lycanthropy", Expression.ACTIVE);
        genetics.arriving(ANA, false);

        // assign and express settle nothing by themselves here: no listener is wired to the powers.
        assertThat(genetics.speciesSignal(ANA)).contains("species:demo:hybrid");
        assertThat(genetics.speciesSignal(ANA)).as("unchanged").isEmpty();
        genetics.adopt(ANA, Genome.EMPTY);
        assertThat(genetics.speciesSignal(ANA)).as("no species any more").isEmpty();

        genetics.arriving(BO, true);
        genetics.assign(BO, "demo:vampire", Map.of());
        assertThat(genetics.speciesSignal(BO)).as("arriving").isEmpty();
        genetics.arriving(BO, false);
        assertThat(genetics.speciesSignal(BO)).as("already known").isEmpty();
    }

    @Test
    void aTemporaryExpressionEndsByItself() {
        genetics.assign(ANA, "demo:vampire", Map.of());

        genetics.expressFor(ANA, "demo:lycanthropy", Expression.ACTIVE, Duration.ofSeconds(30));
        assertThat(genetics.species(ANA)).map(Species::name).contains("Hybrid");
        assertThat(genetics.expression(ANA, "demo:lycanthropy")).contains(Expression.ACTIVE);

        clock.advance(29_000);
        genetics.tick();
        assertThat(genetics.species(ANA)).map(Species::name).contains("Hybrid");

        clock.advance(1_000);
        genetics.tick();
        assertThat(genetics.species(ANA)).map(Species::name).contains("Vampire");
        assertThat(genetics.expression(ANA, "demo:lycanthropy")).contains(Expression.DORMANT);
        assertThat(genetics.of(ANA).expression())
                .as("nothing temporary is saved")
                .isEmpty();
    }

    @Test
    void aConditionThatThrowsCostsOnlyItsOwnTrigger() {
        genetics.register(new GeneTrigger("demo:vampirism", Expression.SUPPRESSED, (player, facts) -> {
            throw new IllegalStateException("broken condition");
        }));
        genetics.register(new GeneTrigger("demo:lycanthropy", Expression.ACTIVE, (player, facts) -> true));
        genetics.assign(ANA, "demo:vampire", Map.of());

        org.assertj.core.api.Assertions.assertThatThrownBy(genetics::tick).hasMessage("broken condition");

        assertThat(genetics.species(ANA)).map(Species::name).contains("Hybrid");
    }

    @Test
    void aTriggerSwitchesAGeneWhileItsConditionHoldsAndSavesNothing() {
        genetics.register(new GeneTrigger("demo:lycanthropy", Expression.ACTIVE, GeneTrigger.Condition.atNight()));
        genetics.register(new GeneTrigger("demo:vampirism", Expression.SUPPRESSED, GeneTrigger.Condition.inSunlight()));
        genetics.assign(ANA, "demo:vampire", Map.of());

        genetics.tick();
        assertThat(genetics.species(ANA)).map(Species::name).contains("Hybrid");

        sunlight = true;
        genetics.tick();
        assertThat(genetics.species(ANA)).as("the sun silences both").isEmpty();
        assertThat(genetics.expression(ANA, "demo:vampirism")).contains(Expression.SUPPRESSED);

        genetics.expressFor(ANA, "demo:vampirism", Expression.ACTIVE, Duration.ofSeconds(10));
        genetics.tick();
        assertThat(genetics.species(ANA))
                .as("a potion outranks the trigger")
                .map(Species::name)
                .contains("Vampire");

        sunlight = false;
        genetics.tick();
        assertThat(genetics.species(ANA)).map(Species::name).contains("Hybrid");
        assertThat(genetics.of(ANA).expression()).isEmpty();
    }

    @Test
    void aBiteTurnsAHumanAndRecordsTheSire() {
        genetics.assign(ANA, "demo:vampire", Map.of());
        genetics.assign(BO, "demo:human", Map.of());
        assertThat(genetics.species(BO)).isEmpty();

        genetics.transmit(ANA, BO, List.of("demo:vampirism"));

        Pair pair = genetics.of(BO).genome().pairs().get("demo:vampirism");
        assertThat(List.of(pair.first(), pair.second())).containsExactlyInAnyOrder("vampire", "none");
        assertThat(genetics.species(BO)).map(Species::name).contains("Vampire");
        assertThat(genetics.of(BO).sire()).contains(ANA.value());
    }

    @Test
    void aPickedHumanHasNoDnaAndIsStillAPickedCharacter() {
        genetics.register("helixcore", Entries.BUILT_IN, Race.HUMAN);

        assertThat(genetics.pick(ANA, Race.HUMAN.id())).isEqualTo("You are now of the race Human.");

        GeneticState kept = new JsonGeneticsStore(playerData).load(ANA);
        assertThat(kept.race()).contains("helixcore:human");
        assertThat(kept.genome().pairs()).isEmpty();
        assertThat(genetics.pick(ANA, "demo:vampire")).isEqualTo("Your character already has its DNA.");
        assertThat(genetics.pick(ANA, List.of("demo:vampire", "demo:human"), Map.of()))
                .isEqualTo("Your character already has its DNA.");
    }

    @Test
    void aPickedTrorkWearsTheGamesTrorkBodyWithItsHealth() {
        powers.register(new Trait("helixcore:max-health", Trait.Stacking.ADD, 0));
        genetics.register("helixcore", Entries.BUILT_IN, Race.TRORK_GENE);
        Race.SHIPPED.forEach(race -> genetics.register("helixcore", Entries.BUILT_IN, race));

        assertThat(genetics.pick(ANA, Race.TRORK.id())).isEqualTo("You are now of the race Trork.");

        assertThat(powers.looks(ANA)).containsEntry("model", "HelixCore_Trork");
        assertThat(powers.trait(ANA, "helixcore:max-health")).isEqualTo(-13);
    }

    @Test
    void theTrorkBodyShipsItsTusksColouredByDefault() throws java.io.IOException {
        var body = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/Server/Models/HelixCore/HelixCore_Trork.json"));
        assertThat(body)
                .contains("\"Parent\": \"Trork\"", "Eyes/Eyes.blockymodel")
                .contains("\"GradientSet\": \"Colored_Cotton\"", "\"GradientId\": \"Cream\"");
        var common = java.nio.file.Path.of("src/main/resources/Common/NPC/HelixCore/Trork");
        assertThat(java.nio.file.Files.readString(common.resolve("Tusks.blockymodel")))
                .contains("R-Fangs", "L-Fangs", "isPiece");
        assertThat(common.resolve("Tusks_Texture.png")).isNotEmptyFile();
    }

    private void pickElf() {
        powers.register(new Trait("demo:speed", Trait.Stacking.MULTIPLY, 1));
        powers.register(new Trait(HitTraits.WEAKNESS_TO + "fire", Trait.Stacking.ADD, 0));
        genetics.register(Gene.of(
                "demo:elf",
                new Allele(
                        "elf",
                        0,
                        List.of(
                                new Contribution.Look("model", "Elf"),
                                new Contribution.Look("demo:ears", "long"),
                                new TraitBonus("demo:strength", 20),
                                new TraitBonus("demo:speed", 1.5),
                                new TraitBonus(HitTraits.WEAKNESS_TO + "fire", 4)))));
        genetics.register(new Race("demo:elf", "Elf", Map.of("demo:elf", new Fixed("elf", "elf"))));
        genetics.pick(ANA, "demo:elf");
    }

    private static String refusal(Result<BodyForm> result) {
        assertThat(result.isFailure()).as("refused").isTrue();
        return result.error().code();
    }

    private void open() {
        genetics.opening("demo", 0, "demo:elf", player -> true);
    }

    @Test
    void theHumanFormDropsTheBodyAndATenthOfTheBonusesButNoPenalty() {
        pickElf();
        open();

        assertThat(genetics.switchForm(ANA, BodyForm.HUMAN).isSuccess()).isTrue();

        assertThat(genetics.form(ANA)).isEqualTo(BodyForm.HUMAN);
        assertThat(powers.looks(ANA)).doesNotContainKey("model").containsEntry("demo:ears", "long");
        assertThat(powers.trait(ANA, "demo:strength")).isEqualTo(18);
        assertThat(powers.trait(ANA, "demo:speed")).isCloseTo(1.45, within(1e-9));
        assertThat(powers.trait(ANA, HitTraits.WEAKNESS_TO + "fire")).isEqualTo(4);
    }

    @Test
    void aSlowRaceIsNoFasterInHumanForm() {
        powers.register(new Trait("demo:speed", Trait.Stacking.MULTIPLY, 1));
        genetics.register(Gene.of(
                "demo:slow",
                new Allele(
                        "slow",
                        0,
                        List.of(
                                new Contribution.Look("model", "Slow"),
                                new TraitBonus("demo:speed", 0.8),
                                new TraitBonus("demo:strength", -5)))));
        genetics.register(new Race("demo:slow", "Slow", Map.of("demo:slow", new Fixed("slow", "slow"))));
        genetics.pick(ANA, "demo:slow");
        genetics.opening("demo", 0, "demo:slow", player -> true);

        genetics.switchForm(ANA, BodyForm.HUMAN);

        assertThat(powers.trait(ANA, "demo:speed")).isCloseTo(0.8, within(1e-9));
        assertThat(powers.trait(ANA, "demo:strength")).isEqualTo(-5);
    }

    @Test
    void theHumanFormNeedsARuleThatAllowsIt() {
        pickElf();

        assertThat(refusal(genetics.switchForm(ANA, BodyForm.HUMAN))).isEqualTo("Appearance.NotOpened");

        Subscription rule = genetics.opening("demo", 0, "demo:elf", player -> false);
        assertThat(refusal(genetics.switchForm(ANA, BodyForm.HUMAN))).isEqualTo("Appearance.NotOpened");
        rule.close();

        assertThat(genetics.form(ANA)).isEqualTo(BodyForm.TRUE);
        assertThat(powers.looks(ANA)).containsEntry("model", "Elf");
    }

    @Test
    void thereIsAThirtySecondWaitBetweenSwitches() {
        pickElf();
        open();
        genetics.switchForm(ANA, BodyForm.HUMAN);

        clock.advance(29_999);
        assertThat(refusal(genetics.switchForm(ANA, BodyForm.TRUE))).isEqualTo("Appearance.TooSoon");
        assertThat(genetics.form(ANA)).isEqualTo(BodyForm.HUMAN);

        clock.advance(1);
        assertThat(genetics.switchForm(ANA, BodyForm.TRUE).isSuccess()).isTrue();
        assertThat(powers.looks(ANA)).containsEntry("model", "Elf");
        assertThat(powers.trait(ANA, "demo:strength")).isEqualTo(20);
    }

    @Test
    void askingForTheFormOneIsInStartsNoWait() {
        pickElf();
        open();

        assertThat(genetics.switchForm(ANA, BodyForm.TRUE).isSuccess()).isTrue();

        assertThat(genetics.switchForm(ANA, BodyForm.HUMAN).isSuccess()).isTrue();
    }

    @Test
    void theFormIsSavedAndARaceChangeStartsInTheTrueForm() {
        pickElf();
        open();
        genetics.switchForm(ANA, BodyForm.HUMAN);

        assertThat(new JsonGeneticsStore(playerData).load(ANA).human()).isTrue();
        genetics.reveal(ANA, "demo:elf");
        assertThat(genetics.form(ANA)).isEqualTo(BodyForm.HUMAN);

        genetics.assign(ANA, "demo:elf", Map.of());
        assertThat(genetics.form(ANA)).isEqualTo(BodyForm.TRUE);
    }

    @Test
    void aRaceWithNoBodyOfItsOwnHasNoHumanForm() {
        genetics.register("helixcore", Entries.BUILT_IN, Race.HUMAN);
        genetics.opening("demo", 0, Race.HUMAN.id(), player -> true);
        genetics.pick(ANA, Race.HUMAN.id());

        assertThat(refusal(genetics.switchForm(ANA, BodyForm.HUMAN))).isEqualTo("Appearance.NoHumanForm");
    }

    @Test
    void humanIsNamedInThePlayersLanguage() {
        genetics.register("helixcore", Entries.BUILT_IN, Race.HUMAN);
        Refusals.words((player, text) ->
                text.key().filter("helixcore.race.human"::equals).isPresent() ? "Humano" : text.fallbackText());
        try {
            RacePick picking = new RacePick(ANA, genetics.races());

            assertThat(picking.view().options())
                    .extracting(RacePick.Option::label)
                    .contains("Humano");
            assertThat(genetics.pick(ANA, Race.HUMAN.id())).isEqualTo("You are now of the race Humano.");
        } finally {
            Refusals.words((player, text) -> text.fallbackText());
        }
    }

    @Test
    void aPickedHumanCanResetToAnotherRace() {
        genetics.register("helixcore", Entries.BUILT_IN, Race.HUMAN);
        genetics.pick(ANA, Race.HUMAN.id());

        var reset = genetics.reset(ANA, List.of("demo:vampire"), Map.of(), () -> true);

        assertThat(reset.isSuccess()).isTrue();
        assertThat(genetics.of(ANA).race()).contains("demo:vampire");
    }

    @Test
    void aPlayerPicksTheirOwnRaceOnlyOnce() {
        assertThat(genetics.pick(ANA, "demo:nope")).isEqualTo("There is no race demo:nope.");
        assertThat(genetics.pick(ANA, "demo:human")).isEqualTo("You are now of the race Human.");
        assertThat(genetics.pick(ANA, "demo:vampire", Map.of())).isEqualTo("Your character already has its DNA.");
        assertThat(genetics.of(ANA).race()).contains("demo:human");
        assertThat(genetics.races()).extracting(race -> race.name()).containsExactly("Human", "Vampire");
    }

    @Test
    void aPickCarriesTheAllelesThePlayerChose() {
        genetics.register(
                new Race("demo:open", "Open", Map.of("demo:vampirism", new Race.Chosen(List.of("none", "vampire")))));

        genetics.pick(ANA, "demo:open", Map.of("demo:vampirism", "vampire"));

        assertThat(genetics.of(ANA).genome().pairs().get("demo:vampirism").first())
                .isEqualTo("vampire");
    }

    @Test
    void mutationRewritesAGeneAndRefusesUnknownOnes() {
        genetics.assign(ANA, "demo:human", Map.of());

        assertThat(genetics.mutate(ANA, "demo:nope", "a", "b").error().code()).isEqualTo("Genetics.UnknownGene");
        assertThat(genetics.mutate(ANA, "demo:vampirism", "vampire", "bat")
                        .error()
                        .code())
                .isEqualTo("Genetics.UnknownAllele");
        assertThat(genetics.mutate(ANA, "demo:vampirism", "vampire", "none").isSuccess())
                .isTrue();

        assertThat(genetics.species(ANA)).map(Species::name).contains("Vampire");
    }

    @Test
    void anHeirOfTwoPlayersCanBeAdopted() {
        genetics.assign(ANA, "demo:vampire", Map.of());
        genetics.assign(BO, "demo:human", Map.of());

        Genome child = genetics.heir(ANA, BO);
        genetics.adopt(BO, child);

        assertThat(child.pairs().get("demo:vampirism")).isEqualTo(new Pair("vampire", "none"));
        assertThat(genetics.of(BO).genome()).isEqualTo(child);
        assertThat(genetics.of(BO).race()).isEmpty();
    }

    @Test
    void geneticsSurviveARestartAndComeBackWhenThePlayerJoins() {
        genetics.assign(ANA, "demo:vampire", Map.of());
        genetics.express(ANA, "demo:lycanthropy", Expression.ACTIVE);
        genetics.reveal(ANA, "demo:lycanthropy");
        var saved = genetics.of(ANA);

        start();
        assertThat(abilities.of(ANA).granted()).isEmpty();
        genetics.load(ANA);

        assertThat(genetics.of(ANA)).isEqualTo(saved);
        assertThat(genetics.species(ANA)).map(Species::name).contains("Hybrid");
        assertThat(abilities.of(ANA).granted()).containsExactlyInAnyOrder("demo:bite", "demo:howl");
    }

    private static final class TestClock extends Clock {

        private Instant now = Instant.parse("2026-11-28T12:00:00Z");

        void advance(long millis) {
            now = now.plusMillis(millis);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    @Test
    void rerollingDrawsTheGeneAgainAsTheRaceDrawsIt() {
        genetics.register(
                new Race("demo:mage", "Mage", Map.of("demo:lycanthropy", new Race.Rolled(Map.of("wolf", 1)))));
        genetics.assign(ANA, "demo:mage", Map.of());
        genetics.mutate(ANA, "demo:lycanthropy", "none", "none");

        Genome next = genetics.reroll(ANA, "demo:lycanthropy").value();

        assertThat(next.pairs().get("demo:lycanthropy")).isEqualTo(new Genome.Pair("wolf", "wolf"));
        assertThat(genetics.of(ANA).genome()).isEqualTo(next);
    }

    @Test
    void aGeneTheRaceFixesAndAPlayerWithNoRaceAreNotRerolled() {
        assertThat(genetics.reroll(ANA, "demo:vampirism").error().code()).isEqualTo("Genetics.NotRolled");
        genetics.assign(ANA, "demo:vampire", Map.of());
        Genome before = genetics.of(ANA).genome();

        assertThat(genetics.reroll(ANA, "demo:vampirism").error().code()).isEqualTo("Genetics.NotRolled");
        assertThat(genetics.of(ANA).genome()).isEqualTo(before);
    }

    @Test
    void aCharacterOfTwoRacesCarriesBothAndRemembersBoth() {
        genetics.register(
                new Race("demo:wolfkin", "Wolfkin", Map.of("demo:lycanthropy", new Race.Fixed("wolf", "wolf"))));
        var both = List.of("demo:human", "demo:wolfkin");

        assertThat(genetics.assignMixed(BO, List.of("demo:human", "demo:nope"), Map.of())
                        .isSuccess())
                .isFalse();
        assertThat(genetics.assignMixed(ANA, List.of("demo:human", "demo:nope"), Map.of())
                        .error()
                        .code())
                .isEqualTo("Genetics.UnknownRace");
        assertThat(genetics.of(ANA).genome().pairs()).isEmpty();

        assertThat(genetics.pick(ANA, both, Map.of())).isEqualTo("Your blood is of Human, Wolfkin.");
        assertThat(genetics.of(ANA).genome().pairs())
                .containsOnlyKeys("demo:vampirism", "demo:lycanthropy")
                .containsEntry("demo:lycanthropy", new Pair("wolf", "wolf"));
        assertThat(genetics.of(ANA).race()).contains("demo:human+demo:wolfkin");
        assertThat(genetics.pick(ANA, both, Map.of())).isEqualTo("Your character already has its DNA.");
        assertThat(genetics.reroll(ANA, "demo:lycanthropy").error().code())
                .as("a mixed character")
                .isEqualTo("Genetics.NotRolled");
    }

    @Test
    void aGeneThePlayerChoseIsNotRerolled() {
        genetics.register(
                new Race("demo:open", "Open", Map.of("demo:vampirism", new Race.Chosen(List.of("none", "vampire")))));
        genetics.assign(ANA, "demo:open", Map.of("demo:vampirism", "vampire"));
        Genome before = genetics.of(ANA).genome();

        assertThat(genetics.reroll(ANA, "demo:vampirism").isSuccess()).isFalse();
        assertThat(genetics.reroll(ANA, "demo:vampirism").error().code()).isEqualTo("Genetics.NotRolled");
        assertThat(genetics.of(ANA).genome()).isEqualTo(before);
    }
}
