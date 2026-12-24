package net.ofatech.helixcore.domain.ports;

import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.rival.Rival;

/** The world rivals visit. */
public interface RivalWorld {

    /**
     * @return whether the player is alive and in a normal world, not one made for one visit such as a dungeon
     */
    boolean reachable(PlayerId player);

    /**
     * Puts a rival's body in the world, some way from its player; called on the thread of that player's world.
     *
     * @param body the entity id the body must have
     * @param name what it is called, with its title
     * @return whether it stands there; not if no place fits
     */
    boolean appear(Rival rival, UUID body, String name);

    /** Takes a body out of the world, with no drops; nothing if it is not loaded. Never waits. */
    void remove(UUID body);
}
