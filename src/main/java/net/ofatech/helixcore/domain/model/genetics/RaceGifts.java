package net.ofatech.helixcore.domain.model.genetics;

import java.util.List;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * What a player is sure to start with as a race, and may be told before picking it. Dormant genes are hidden and
 * never counted.
 *
 * @param gives what the sure genes give; species add their own gifts later and are not here
 * @param chance whether a gene that shows is rolled, so the character may get more than {@code gives}
 */
public record RaceGifts(List<Contribution> gives, boolean chance) {

    public RaceGifts {
        gives = List.copyOf(gives);
    }
}
