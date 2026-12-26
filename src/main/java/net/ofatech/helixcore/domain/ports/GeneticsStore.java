package net.ofatech.helixcore.domain.ports;

import java.util.Collection;
import java.util.Set;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;

/** Where characters' genetics are kept between sessions. */
public interface GeneticsStore {

    /**
     * @param player the player
     * @return what was saved, or {@link GeneticState#EMPTY}
     */
    GeneticState load(PlayerId player);

    void save(PlayerId player, GeneticState state);

    /**
     * @param everyone every player the server knows, asked until sires saved by older versions have been read once
     * @return everyone ever saved as sired by this player; some of them may no longer be
     */
    default Set<PlayerId> sired(PlayerId sire, Supplier<Collection<PlayerId>> everyone) {
        return Set.of();
    }
}
