package net.ofatech.helixcore.domain.ports;

import java.util.Optional;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.world.HomeRules;

/** Looks at the blocks of a house, and keeps townspeople in one. */
public interface Rooms {

    /**
     * Follows the air out from a block until walls stop it, then through each door into the next room, for as
     * long as the rooms are closed.
     *
     * @param rules which blocks are doors and beds, and how far to look
     * @return what was found; must be asked on the thread of that world
     */
    HomeRules.Room look(String world, int x, int y, int z, HomeRules rules);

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
