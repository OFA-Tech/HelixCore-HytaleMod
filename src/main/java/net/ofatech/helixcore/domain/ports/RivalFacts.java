package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;

/** What decides whether a player may have a rival. */
public interface RivalFacts {

    int level(PlayerId player);

    boolean dueling(PlayerId player);
}
