package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Felling;

/** The trees a camp may cut, as they stand on loaded land. */
public interface CampWoods {

    /** @param cells the blocks to take, in the order to take them */
    record Tree(BlockSpot base, String sapling, List<Felling.Cell> cells) {}

    /** The trees on the camp's hut plots; empty while that cannot be told. */
    Optional<List<Tree>> onPlots(Camp camp);

    /** A new tick of the world. */
    default void tick(String world) {}

    /** The camp is gone. */
    default void forget(UUID camp) {}

    /** Another tree in reach to remember. */
    Optional<BlockSpot> find(Camp camp);

    /** Food bushes seen while looking for trees. */
    default List<BlockSpot> bushes(Camp camp) {
        return List.of();
    }

    /**
     * A second look at a remembered tree. Empty while it cannot be told; holding nothing once it is no longer a tree the
     * camp may cut.
     */
    Optional<Optional<Tree>> look(Camp camp, BlockSpot base);
}
