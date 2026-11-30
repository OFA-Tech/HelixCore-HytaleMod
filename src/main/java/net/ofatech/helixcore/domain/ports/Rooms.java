package net.ofatech.helixcore.domain.ports;

import java.util.Optional;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.world.HomeRules;

/** Looks at the blocks of a room, and keeps a townsperson in one. */
public interface Rooms {

    /**
     * Follows the air out from a block until walls stop it.
     *
     * @param largest how many blocks of air to follow before giving the space up as open
     * @return what was found; must be asked on the thread of that world
     */
    HomeRules.Room look(String world, int x, int y, int z, int largest);

    /**
     * Puts a townsperson in the world.
     *
     * @return their entity, or empty for a role the game does not have
     */
    Optional<UUID> settle(String world, int x, int y, int z, String role);

    /**
     * Sees to a townsperson whose room has a player near it: one who is gone is told so, and one who strayed
     * is brought back.
     *
     * @param farthest how far from the block they may be, in blocks
     * @return false if the entity is no longer in the world
     */
    boolean keep(String world, int x, int y, int z, UUID entity, int farthest);

    /** Takes a townsperson out of the world. */
    void dismiss(String world, UUID entity);
}
