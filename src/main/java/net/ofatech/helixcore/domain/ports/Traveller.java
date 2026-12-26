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

    /** Why this player may not set out at all, asked before anything is paid. */
    default java.util.Optional<net.ofatech.controlcore.domain.result.Error> held(PlayerId player) {
        return java.util.Optional.empty();
    }
}
