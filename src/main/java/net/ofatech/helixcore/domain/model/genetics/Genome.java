package net.ofatech.helixcore.domain.model.genetics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * A character's DNA: the two alleles of every gene they carry. This is the only thing saved about what a character
 * is; species, powers and appearance are worked out from it.
 *
 * @param pairs the alleles by gene id
 */
public record Genome(Map<String, Pair> pairs) {

    public static final Genome EMPTY = new Genome(Map.of());

    /**
     * The two alleles a character carries of one gene.
     *
     * @param first one allele's id
     * @param second the other allele's id; the same id twice is allowed
     */
    public record Pair(String first, String second) {

        public Pair {
            Guard.notBlank(first, "first");
            Guard.notBlank(second, "second");
        }
    }

    public Genome {
        pairs = Map.copyOf(pairs);
    }

    public Genome with(String geneId, Pair pair) {
        Map<String, Pair> next = new HashMap<>(pairs);
        next.put(geneId, pair);
        return new Genome(next);
    }

    /**
     * Works out what a character gets from their DNA right now. Pure: it reads no clock or store.
     *
     * @param expression the state of the genes that are not in their initial state, by gene id
     * @param genes looks a registered gene up by id; genes no mod registers any more give nothing
     * @return what every shown allele of every active gene gives, genes in id order
     */
    public List<Contribution> phenotype(Map<String, Expression> expression, Function<String, Optional<Gene>> genes) {
        List<Contribution> gives = new ArrayList<>();
        new TreeMap<>(pairs)
                .forEach((geneId, pair) -> genes.apply(geneId).ifPresent(gene -> {
                    if (expression.getOrDefault(geneId, gene.initial()) == Expression.ACTIVE) {
                        gene.shown(pair).forEach(allele -> gives.addAll(allele.gives()));
                    }
                }));
        return gives;
    }
}
