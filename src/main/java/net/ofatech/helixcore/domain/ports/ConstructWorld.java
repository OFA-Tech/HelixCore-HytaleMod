package net.ofatech.helixcore.domain.ports;

import java.time.Duration;
import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.action.Blueprint;

/** The blocks of the world, as far as constructs need them. */
public interface ConstructWorld {

    /**
     * Looks at what stands in front of a player: the cube of that many blocks a side that starts two blocks
     * ahead of them at foot level, centred on the way they face.
     *
     * @param player the player
     * @param size the side of the cube, in blocks
     * @return every block in it that is not empty; none if the player is not in a world
     */
    List<Blueprint.Cell> scan(PlayerId player, int size);

    /**
     * Conjures blocks in front of a player, facing the way they look, that vanish again. Only empty space is
     * filled.
     *
     * @param player the player
     * @param cells where the blocks go
     * @param blockId the id of the kind of block, as the game names it
     * @param lasts how long they stay
     */
    void build(PlayerId player, List<Blueprint.Cell> cells, String blockId, Duration lasts);
}
