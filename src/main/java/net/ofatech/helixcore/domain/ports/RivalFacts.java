package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;

/** What decides whether a player may have a rival, and whether one may come now. */
public interface RivalFacts {

    int level(PlayerId player);

    boolean dueling(PlayerId player);

    boolean online(PlayerId player);

    boolean fighting(PlayerId player);

    /**
     * @return whether they are in one of their homes or close to it
     */
    boolean nearHome(PlayerId player);
}
