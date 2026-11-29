package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;

/** What a creature's tactics ask about an NPC in the world. */
public interface ActorFacts {

    /**
     * @param actor an NPC, by its entity id
     * @return whether it hurt something or was hurt in the last few seconds
     */
    boolean fighting(PlayerId actor);

    /**
     * @param actor an NPC, by its entity id
     * @return its health as a part of its maximum, from 0 to 1; 1 if unknown
     */
    double healthFraction(PlayerId actor);
}
