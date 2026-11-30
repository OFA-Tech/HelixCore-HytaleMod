package net.ofatech.helixcore.domain.ports;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.world.Home;

/** Where players stand, and moving them. */
public interface Places {

    /**
     * @return where the player stands; empty for one who is in no world
     */
    Optional<Home.Spot> where(PlayerId player);

    /** Moves a player to a spot in the world they are in. */
    void move(PlayerId player, Home.Spot to);
}
