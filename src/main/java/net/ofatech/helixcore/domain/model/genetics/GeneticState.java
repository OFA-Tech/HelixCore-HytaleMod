package net.ofatech.helixcore.domain.model.genetics;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;

/**
 * Everything saved about one character's genetics.
 *
 * @param genome the DNA
 * @param expression the state of the genes that left their initial state, by gene id
 * @param revealed dormant genes the player has discovered
 * @param sire the player whose genes were last passed to this one, if any
 * @param race the race preset the DNA started from, if any
 * @param originals the pair each radiation-changed gene had before its first change, for the cure
 */
public record GeneticState(
        Genome genome,
        Map<String, Expression> expression,
        Set<String> revealed,
        Optional<UUID> sire,
        Optional<String> race,
        Map<String, Genome.Pair> originals,
        boolean human) {

    public static final GeneticState EMPTY =
            new GeneticState(Genome.EMPTY, Map.of(), Set.of(), Optional.empty(), Optional.empty());

    public GeneticState {
        expression = Map.copyOf(expression);
        revealed = Set.copyOf(revealed);
        originals = Map.copyOf(originals);
    }

    public GeneticState(
            Genome genome,
            Map<String, Expression> expression,
            Set<String> revealed,
            Optional<UUID> sire,
            Optional<String> race) {
        this(genome, expression, revealed, sire, race, Map.of(), false);
    }

    public GeneticState(
            Genome genome,
            Map<String, Expression> expression,
            Set<String> revealed,
            Optional<UUID> sire,
            Optional<String> race,
            Map<String, Genome.Pair> originals) {
        this(genome, expression, revealed, sire, race, originals, false);
    }

    public GeneticState withHuman(boolean form) {
        return new GeneticState(genome, expression, revealed, sire, race, originals, form);
    }

    /**
     * @return true while no race was picked and no DNA given; a picked Human has a race and no DNA
     */
    public boolean unpicked() {
        return genome.pairs().isEmpty() && race.isEmpty();
    }

    /** A gene changed this way is wanted as it is now, so the cure forgets what it was before radiation. */
    public GeneticState withGenome(Genome next) {
        Map<String, Genome.Pair> kept = new HashMap<>(originals);
        kept.keySet()
                .removeIf(gene ->
                        !Objects.equals(genome.pairs().get(gene), next.pairs().get(gene)));
        return new GeneticState(next, expression, revealed, sire, race, kept, human);
    }

    public GeneticState withExpression(String geneId, Expression state) {
        Map<String, Expression> next = new HashMap<>(expression);
        next.put(geneId, state);
        return new GeneticState(genome, next, revealed, sire, race, originals, human);
    }

    public GeneticState withRevealed(String geneId) {
        Set<String> next = new HashSet<>(revealed);
        next.add(geneId);
        return new GeneticState(genome, expression, next, sire, race, originals, human);
    }

    public GeneticState withOriginals(Map<String, Genome.Pair> next) {
        return new GeneticState(genome, expression, revealed, sire, race, next, human);
    }

    public GeneticState withSire(UUID giver) {
        return new GeneticState(genome, expression, revealed, Optional.of(giver), race, originals, human);
    }
}
