package net.ofatech.helixcore.domain.model.genetics;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * A place in the DNA. Every character carries two alleles of each gene they have; which of the two shows is
 * decided by dominance, and whether the gene does anything at all by its {@link Expression}.
 *
 * @param id unique id, for example {@code mymod:lycanthropy}
 * @param alleles the variants this gene can have
 * @param codominant whether two different alleles both show (as in blood types); otherwise the more dominant wins
 * @param initial the expression a character starts with; {@code DORMANT} for genes that must be awakened
 * @param radiation whether its author lets radiation change it; off unless said
 */
public record Gene(String id, List<Allele> alleles, boolean codominant, Expression initial, boolean radiation) {

    public Gene(String id, List<Allele> alleles, boolean codominant, Expression initial) {
        this(id, alleles, codominant, initial, false);
    }

    /**
     * One variant of a gene.
     *
     * @param id the allele's id, unique within its gene, for example {@code wolf}
     * @param dominance the higher number shows when two alleles differ; equal numbers both show
     * @param gives what the character gets while this allele shows
     */
    public record Allele(String id, int dominance, List<Contribution> gives) {

        public Allele {
            Guard.notBlank(id, "id");
            gives = List.copyOf(Guard.notNull(gives, "gives"));
        }
    }

    /** Whether a gene a character carries does anything right now: DNA is what you have, expression what is on. */
    public enum Expression {
        ACTIVE,
        /** Carried but silent, and hidden from the player until revealed. */
        DORMANT,
        /** Switched off from outside, for example by a cure or a ward. */
        SUPPRESSED
    }

    public Gene {
        Guard.notBlank(id, "id");
        Guard.notNull(initial, "initial");
        alleles = List.copyOf(Guard.notNull(alleles, "alleles"));
        if (alleles.isEmpty()) {
            throw new DomainException("Gene " + id + " needs at least one allele");
        }
        if (alleles.stream().map(Allele::id).distinct().count() != alleles.size()) {
            throw new DomainException("Gene " + id + " has two alleles with the same id");
        }
    }

    public static Gene of(String id, Allele... alleles) {
        return new Gene(id, List.of(alleles), false, Expression.ACTIVE);
    }

    public Gene asCodominant() {
        return new Gene(id, alleles, true, initial, radiation);
    }

    public Gene startingDormant() {
        return new Gene(id, alleles, codominant, Expression.DORMANT, radiation);
    }

    public Gene openToRadiation() {
        return new Gene(id, alleles, codominant, initial, true);
    }

    public Optional<Allele> allele(String alleleId) {
        return alleles.stream().filter(allele -> allele.id().equals(alleleId)).findFirst();
    }

    /**
     * @param pair the two alleles a character carries
     * @return the alleles that show: both when they tie or the gene is codominant, else the more dominant one;
     *     allele ids this gene does not know are ignored
     */
    public List<Allele> shown(Genome.Pair pair) {
        Optional<Allele> first = allele(pair.first());
        Optional<Allele> second = allele(pair.second());
        if (first.isEmpty() || second.isEmpty() || pair.first().equals(pair.second())) {
            return first.or(() -> second).map(List::of).orElse(List.of());
        }
        int difference = first.get().dominance() - second.get().dominance();
        if (codominant || difference == 0) {
            return List.of(first.get(), second.get());
        }
        return List.of(difference > 0 ? first.get() : second.get());
    }
}
