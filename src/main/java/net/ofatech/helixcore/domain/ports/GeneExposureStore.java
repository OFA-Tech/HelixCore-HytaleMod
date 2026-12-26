package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.GeneExposure;

public interface GeneExposureStore {

    GeneExposure load(PlayerId player);

    /** @return false if it could not be kept */
    boolean save(PlayerId player, GeneExposure exposure);
}
