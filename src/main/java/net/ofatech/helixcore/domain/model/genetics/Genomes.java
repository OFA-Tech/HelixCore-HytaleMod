package net.ofatech.helixcore.domain.model.genetics;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.random.RandomGenerator;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.genetics.Genome.Pair;
import net.ofatech.helixcore.domain.model.genetics.Race.Chosen;
import net.ofatech.helixcore.domain.model.genetics.Race.Fixed;
import net.ofatech.helixcore.domain.model.genetics.Race.Rolled;

/** The ways DNA comes to be and changes. Pure: randomness comes from the generator passed in. */
public final class Genomes {

    private Genomes() {}

    /**
     * Rolls one gene again, as the race rolls it for a new character: a new grimoire, a new magic.
     *
     * @return the new pair; empty if the race does not roll that gene (it fixes it, or the player chose it)
     */
    public static java.util.Optional<Pair> reroll(Race race, String geneId, RandomGenerator random) {
        return race.loci().get(geneId) instanceof Rolled rolled
                ? java.util.Optional.of(new Pair(draw(rolled, random), draw(rolled, random)))
                : java.util.Optional.empty();
    }

    /**
     * Rolls the DNA of a new character of a race.
     *
     * @param race the race
     * @param choices the allele picked for each gene the race lets the player choose
     * @param random the dice
     * @return the genome, or why a choice was refused
     */
    public static Result<Genome> roll(Race race, Map<String, String> choices, RandomGenerator random) {
        Map<String, Pair> pairs = new HashMap<>();
        for (Map.Entry<String, Race.Locus> locus : new TreeMap<>(race.loci()).entrySet()) {
            String gene = locus.getKey();
            switch (locus.getValue()) {
                case Fixed fixed -> pairs.put(gene, new Pair(fixed.first(), fixed.second()));
                case Rolled rolled -> pairs.put(gene, new Pair(draw(rolled, random), draw(rolled, random)));
                case Chosen chosen -> {
                    String picked = choices.getOrDefault(gene, chosen.options().getFirst());
                    if (!chosen.options().contains(picked)) {
                        return Result.failure(Error.validation(
                                "Genetics.NotAnOption",
                                Text.key(
                                                "helixcore.refusal.genetics_not_an_option",
                                                "{picked} is not an option for {gene}; pick one of {options}.")
                                        .with("picked", picked, "gene", gene, "options", chosen.options())));
                    }
                    pairs.put(gene, new Pair(picked, picked));
                }
            }
        }
        return Result.success(new Genome(pairs));
    }

    /**
     * The DNA of a character of mixed heritage: each race is rolled as a parent would be, and the child takes
     * one allele of each gene from each side. A gene only one race carries comes whole from that race, so a
     * child of a vampire and a werewolf has both bloodlines.
     *
     * @param races the races, at least one; with more than two, the third is mixed into the child of the
     *     first two, and so on
     * @param choices the allele picked for each gene a race lets the player choose
     * @param random the dice
     * @return the genome, or the first failure of a roll
     */
    public static Result<Genome> mixed(List<Race> races, Map<String, String> choices, RandomGenerator random) {
        Genome child = null;
        for (Race race : races) {
            Result<Genome> rolled = roll(race, choices, random);
            if (!rolled.isSuccess()) {
                return rolled;
            }
            child = child == null ? rolled.value() : heir(child, rolled.value(), random);
        }
        return child == null
                ? Result.failure(Error.validation(
                        "Genetics.NoRace",
                        Text.key("helixcore.refusal.genetics_no_race", "A character needs at least one race.")))
                : Result.success(child);
    }

    /**
     * Passes genes on, as a bite or a blood rite does: for each gene the giver carries, one of their two alleles
     * (at random) replaces one of the receiver's (at random). A receiver who lacked the gene carries the given
     * allele twice.
     *
     * @param giver whose alleles are passed on
     * @param receiver whose DNA changes
     * @param geneIds the genes to pass; genes the giver does not carry are skipped
     * @param random where the picks come from
     * @return the receiver's new DNA
     */
    public static Genome transmit(Genome giver, Genome receiver, Collection<String> geneIds, RandomGenerator random) {
        Genome next = receiver;
        for (String gene : new TreeSet<>(geneIds)) {
            Pair from = giver.pairs().get(gene);
            if (from == null) {
                continue;
            }
            String given = one(from, random);
            Pair own = receiver.pairs().get(gene);
            if (own == null) {
                next = next.with(gene, new Pair(given, given));
            } else {
                next = next.with(
                        gene, random.nextBoolean() ? new Pair(given, own.second()) : new Pair(own.first(), given));
            }
        }
        return next;
    }

    /**
     * Mixes two characters' DNA into a child's: per gene, one allele at random from each parent. A gene only one
     * parent carries gets both alleles from that parent, each picked at random.
     *
     * @param mother one parent's DNA
     * @param father the other parent's DNA
     * @param random where the picks come from
     * @return the child's DNA
     */
    public static Genome heir(Genome mother, Genome father, RandomGenerator random) {
        Map<String, Pair> pairs = new HashMap<>();
        TreeSet<String> genes = new TreeSet<>(mother.pairs().keySet());
        genes.addAll(father.pairs().keySet());
        for (String gene : genes) {
            Pair first = mother.pairs().getOrDefault(gene, father.pairs().get(gene));
            Pair second = father.pairs().getOrDefault(gene, mother.pairs().get(gene));
            pairs.put(gene, new Pair(one(first, random), one(second, random)));
        }
        return new Genome(pairs);
    }

    private static String one(Pair pair, RandomGenerator random) {
        return random.nextBoolean() ? pair.first() : pair.second();
    }

    private static String draw(Rolled rolled, RandomGenerator random) {
        Map<String, Integer> weights = new TreeMap<>(rolled.weights());
        int roll = random.nextInt(
                weights.values().stream().mapToInt(Integer::intValue).sum());
        for (Map.Entry<String, Integer> option : weights.entrySet()) {
            roll -= option.getValue();
            if (roll < 0) {
                return option.getKey();
            }
        }
        throw new IllegalStateException("unreachable: the roll is below the sum of the weights");
    }
}
