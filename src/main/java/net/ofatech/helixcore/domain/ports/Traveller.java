package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.world.Waypoint;

/** Moves a player to a place. */
public interface Traveller {

    /**
     * @return whether the journey began; {@code false} for a player not in a world or a world the game does not
     *     have
     */
    boolean send(PlayerId player, Waypoint to);
}
