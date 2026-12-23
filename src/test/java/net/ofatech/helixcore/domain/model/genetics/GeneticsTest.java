package net.ofatech.helixcore.domain.model.genetics;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import net.ofatech.helixcore.domain.model.genetics.Gene.Allele;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.Genome.Pair;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant;
import net.ofatech.helixcore.domain.model.power.Contribution.Look;
import net.ofatech.helixcore.domain.model.power.Contribution.SpeciesTag;
import org.junit.jupiter.api.Test;

class GeneticsTest {

    private static final Gene EYES = Gene.of(
            "demo:eyes",
            new Allele("brown", 2, List.of(new Look("eyes", "brown"))),
            new Allele("blue", 1, List.of(new Look("eyes", "blue"))));
    private static final Gene BLOOD = Gene.of(
                    "demo:blood",
                    new Allele("a", 1, List.of(new Look("blood", "A"))),
                    new Allele("b", 1, List.of(new Look("blood", "B"))),
                    new Allele("o", 0, List.of()))
            .asCodominant();
    private static final Gene WOLF = Gene.of(
                    "demo:wolf",
                    new Allele("wolf", 1, List.of(new SpeciesTag("werewolf"), new AbilityGrant("demo:howl"))),
                    new Allele("none", 0, List.of()))
            .startingDormant();
    private static final Map<String, Gene> GENES = Map.of(EYES.id(), EYES, BLOOD.id(), BLOOD, WOLF.id(), WOLF);

    private static List<Contribution> phenotype(Genome genome, Map<String, Expression> expression) {
        return genome.phenotype(expression, id -> Optional.ofNullable(GENES.get(id)));
    }

    @Test
    void theDominantAlleleShowsAndARecessiveOneNeedsTwoCopies() {
        assertThat(EYES.shown(new Pair("blue", "brown"))).extracting(Allele::id).containsExactly("brown");
        assertThat(EYES.shown(new Pair("blue", "blue"))).extracting(Allele::id).containsExactly("blue");
    }

    @Test
    void codominantAllelesBothShow() {
        assertThat(BLOOD.shown(new Pair("a", "b"))).extracting(Allele::id).containsExactly("a", "b");
        assertThat(BLOOD.shown(new Pair("a", "o"))).extracting(Allele::id).containsExactly("a", "o");
    }

    @Test
    void aDormantGeneGivesNothingUntilItIsExpressed() {
        Genome genome =
                Genome.EMPTY.with(EYES.id(), new Pair("brown", "blue")).with(WOLF.id(), new Pair("wolf", "none"));

        assertThat(phenotype(genome, Map.of())).containsExactly(new Look("eyes", "brown"));
        assertThat(phenotype(genome, Map.of(WOLF.id(), Expression.ACTIVE)))
                .containsExactly(new Look("eyes", "brown"), new SpeciesTag("werewolf"), new AbilityGrant("demo:howl"));
        assertThat(phenotype(genome, Map.of(EYES.id(), Expression.SUPPRESSED))).isEmpty();
    }

    @Test
    void aGeneNoModRegistersAnyMoreIsCarriedButGivesNothing() {
        Genome genome = Genome.EMPTY.with("gone:gene", new Pair("x", "y")).with(EYES.id(), new Pair("blue", "blue"));

        assertThat(phenotype(genome, Map.of())).containsExactly(new Look("eyes", "blue"));
    }

    @Test
    void aCharacterIsTheSpeciesMatchingTheMostOfTheirTags() {
        Species vampire = new Species("demo:vampire", "Vampire", Set.of("vampire"));
        Species werewolf = new Species("demo:werewolf", "Werewolf", Set.of("werewolf"));
        Species hybrid = new Species("demo:hybrid", "Hybrid", Set.of("vampire", "werewolf"));
        List<Species> known = List.of(vampire, werewolf, hybrid);

        assertThat(Species.of(Set.of("vampire"), known)).contains(vampire);
        assertThat(Species.of(Set.of("vampire", "werewolf", "witch"), known)).contains(hybrid);
        assertThat(Species.of(Set.of("witch"), known)).isEmpty();
    }

    @Test
    void aRaceFillsFixedChosenAndRolledGenes() {
        Race race = new Race(
                "demo:villager",
                "Villager",
                Map.of(
                        EYES.id(), new Race.Chosen(List.of("brown", "blue")),
                        BLOOD.id(), new Race.Fixed("a", "o"),
                        WOLF.id(), new Race.Rolled(Map.of("wolf", 1, "none", 9))));

        Genome picked =
                Genomes.roll(race, Map.of(EYES.id(), "blue"), new Random(1)).value();
        Genome unpicked = Genomes.roll(race, Map.of(), new Random(1)).value();

        assertThat(picked.pairs().get(EYES.id())).isEqualTo(new Pair("blue", "blue"));
        assertThat(unpicked.pairs().get(EYES.id())).isEqualTo(new Pair("brown", "brown"));
        assertThat(picked.pairs().get(BLOOD.id())).isEqualTo(new Pair("a", "o"));
        assertThat(Genomes.roll(race, Map.of(EYES.id(), "green"), new Random(1))
                        .error()
                        .code())
                .isEqualTo("Genetics.NotAnOption");
    }

    @Test
    void rolledAllelesFollowTheirWeights() {
        Race race = new Race("demo:r", "R", Map.of(WOLF.id(), new Race.Rolled(Map.of("wolf", 1, "none", 9))));
        Random random = new Random(7);
        Map<String, Integer> seen = new HashMap<>();
        for (int roll = 0; roll < 5000; roll++) {
            Pair pair = Genomes.roll(race, Map.of(), random).value().pairs().get(WOLF.id());
            seen.merge(pair.first(), 1, Integer::sum);
            seen.merge(pair.second(), 1, Integer::sum);
        }

        assertThat(seen.get("wolf")).isBetween(800, 1200);
        assertThat(seen.get("none")).isBetween(8800, 9200);
    }

    @Test
    void transmissionPassesOneAlleleOfEachNamedGene() {
        Genome giver =
                Genome.EMPTY.with(WOLF.id(), new Pair("wolf", "wolf")).with(EYES.id(), new Pair("brown", "brown"));
        Genome receiver = Genome.EMPTY.with(EYES.id(), new Pair("blue", "blue"));

        Genome bitten = Genomes.transmit(giver, receiver, List.of(WOLF.id(), "demo:absent"), new Random(3));

        assertThat(bitten.pairs().get(WOLF.id())).isEqualTo(new Pair("wolf", "wolf"));
        assertThat(bitten.pairs().get(EYES.id()))
                .as("genes not named are untouched")
                .isEqualTo(new Pair("blue", "blue"));

        Genome again = Genomes.transmit(
                giver, bitten.with(WOLF.id(), new Pair("none", "none")), List.of(WOLF.id()), new Random(3));
        assertThat(List.of(
                        again.pairs().get(WOLF.id()).first(),
                        again.pairs().get(WOLF.id()).second()))
                .containsExactlyInAnyOrder("wolf", "none");
    }

    @Test
    void whichOfAParentsTwoAllelesAnHeirGetsIsChance() {
        Genome mother = Genome.EMPTY.with(EYES.id(), new Pair("brown", "blue"));
        Genome father = Genome.EMPTY.with(EYES.id(), new Pair("blue", "blue"));
        java.util.Set<String> fromMother = new java.util.HashSet<>();

        // One generator for all draws: the first draw of small seeds is the same for each.
        Random random = new Random(1);
        for (int draw = 0; draw < 20; draw++) {
            fromMother.add(
                    Genomes.heir(mother, father, random).pairs().get(EYES.id()).first());
        }

        assertThat(fromMother).containsExactlyInAnyOrder("brown", "blue");
    }

    @Test
    void anHeirGetsOneAlleleFromEachParent() {
        Genome mother =
                Genome.EMPTY.with(EYES.id(), new Pair("brown", "brown")).with(WOLF.id(), new Pair("wolf", "wolf"));
        Genome father = Genome.EMPTY.with(EYES.id(), new Pair("blue", "blue"));

        for (int seed = 0; seed < 20; seed++) {
            Genome child = Genomes.heir(mother, father, new Random(seed));

            assertThat(child.pairs().get(EYES.id())).isEqualTo(new Pair("brown", "blue"));
            assertThat(child.pairs().get(WOLF.id()))
                    .as("a gene only one parent carries")
                    .isEqualTo(new Pair("wolf", "wolf"));
        }
    }

    @Test
    void aMixKeepsItsBloodlinesAndARuleForItOnlyAddsAndRemoves() {
        Contribution sunburn = new Contribution.TraitBonus("sunburn", 1);
        Contribution charm = new Contribution.AbilityGrant("mesmerise");
        Contribution bite = new Contribution.AbilityGrant("hybrid-bite");
        Contribution ritual = new Contribution.AbilityGrant("dark-ritual");
        Species vampire = new Species("v", "Vampire", Set.of("vampire"), List.of(sunburn, charm));
        Species werewolf = new Species("w", "Werewolf", Set.of("werewolf"));
        Species witch = new Species("x", "Witch", Set.of("witch"));
        List<Species> pure = List.of(vampire, werewolf, witch);

        Species two = Species.of(Set.of("vampire", "werewolf"), pure).orElseThrow();
        assertThat(two.name()).isEqualTo("Vampire-Werewolf");
        assertThat(two.id()).isEqualTo("v+w");
        assertThat(two.gives()).as("everything of both").containsExactly(sunburn, charm);
        assertThat(two.bloodlines()).isEqualTo(2);
        assertThat(Species.of(Set.of("vampire", "werewolf", "witch"), pure)
                        .orElseThrow()
                        .name())
                .isEqualTo("Vampire-Werewolf-Witch");

        Species hybrid = new Species("h", "Hybrid", Set.of("vampire", "werewolf"), List.of(bite), List.of("sunburn"));
        Species tribrid = new Species("t", "Tribrid", Set.of("vampire", "werewolf", "witch"), List.of(ritual));
        List<Species> ruled = List.of(vampire, werewolf, witch, hybrid, tribrid);

        Species named = Species.of(Set.of("vampire", "werewolf"), ruled).orElseThrow();
        assertThat(named.name()).isEqualTo("Hybrid");
        assertThat(named.id()).isEqualTo("h");
        assertThat(named.gives())
                .as("the vampire's gifts are not written again, and the hybrid's are added")
                .containsExactlyInAnyOrder(sunburn, charm, bite);
        assertThat(named.removes()).as("what the mix takes away").containsExactly("sunburn");

        Species three =
                Species.of(Set.of("vampire", "werewolf", "witch"), ruled).orElseThrow();
        assertThat(three.name()).as("the most particular rule names it").isEqualTo("Tribrid");
        assertThat(three.gives())
                .as("and the hybrid's rule still holds for a tribrid")
                .containsExactlyInAnyOrder(sunburn, charm, bite, ritual);
        assertThat(three.removes()).containsExactly("sunburn");

        assertThat(Species.of(Set.of("vampire", "witch"), ruled).orElseThrow().name())
                .as("a mix nobody wrote a rule for")
                .isEqualTo("Vampire-Witch");
        assertThat(Species.of(Set.of("vampire"), ruled).orElseThrow()).isSameAs(vampire);
    }

    @Test
    void aChildOfTwoRacesCarriesBothBloodlines() {
        Race vampires = new Race("rv", "Vampire", Map.of("fang", new Race.Fixed("vamp", "vamp")));
        Race wolves = new Race("rw", "Werewolf", Map.of("fur", new Race.Fixed("wolf", "wolf")));
        Race witches = new Race("rx", "Witch", Map.of("craft", new Race.Fixed("witch", "witch")));

        Genome child = Genomes.mixed(List.of(vampires, wolves, witches), Map.of(), new java.util.Random(3))
                .value();

        assertThat(child.pairs().keySet()).containsExactlyInAnyOrder("fang", "fur", "craft");
        assertThat(child.pairs().get("fur").first()).isEqualTo("wolf");
        assertThat(Genomes.mixed(List.of(), Map.of(), new java.util.Random(3)).isSuccess())
                .isFalse();
    }
}
