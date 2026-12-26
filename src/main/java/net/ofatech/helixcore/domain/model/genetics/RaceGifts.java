package net.ofatech.helixcore.domain.model.genetics;

import java.util.List;
import java.util.Map;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * What a player is sure to start with as a race, and may be told before picking it. Dormant genes are hidden and
 * never counted. The species the sure genes make are included.
 *
 * @param gives what the sure genes and their species give
 * @param scales the factor a sure species puts on a trait's total, as {@code Species} has them
 * @param chance whether a gene that shows is rolled, so the character may get more than {@code gives}
 */
public record RaceGifts(List<Contribution> gives, boolean chance, Map<String, Double> scales) {

    public RaceGifts(List<Contribution> gives, boolean chance) {
        this(gives, chance, Map.of());
    }

    public RaceGifts {
        gives = List.copyOf(gives);
        scales = Map.copyOf(scales);
    }
}
