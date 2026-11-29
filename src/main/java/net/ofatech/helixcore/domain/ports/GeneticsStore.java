package net.ofatech.helixcore.domain.ports;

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
}
