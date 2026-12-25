package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Plant;

/** What founding asks about new land. Empty always means it cannot be read now. */
public interface TribeLand {

    /**
     * @param y the height of the ground at the spot
     * @param trees how many trees a camp may cut stand within reach
     */
    record Survey(int y, boolean soil, boolean flat, boolean water, int trees) {}

    /** The wild plants on the hut plots around the spot. */
    Optional<List<Plant>> plants(String world, int x, int z);

    Optional<Survey> survey(String world, int x, int z);

    /** Whether a claim or a home is within the margin. */
    Optional<Boolean> claimed(BlockSpot at, int margin);

    Optional<BlockSpot> spawn(String world);
}
