package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Plant;

/** What founding asks about new land. Empty always means it cannot be read now. */
public interface TribeLand {

    /**
     * @param y the first block of air above the ground at the spot
     * @param trees how many trees a camp may cut stand within reach
     */
    record Survey(int y, boolean soil, boolean flat, boolean water, int trees) {}

    /** The wild plants on the hut plots around the spot. */
    Optional<List<Plant>> plants(String world, int x, int z);

    /**
     * Founding calls this for each waiting cell while holding its lock. One call does a slice of at most 1 ms, from a
     * per-tick budget all cells share, keeps its place, and is empty until the survey is done.
     */
    Optional<Survey> survey(String world, int x, int z);

    /** As {@link #survey(String, int, int)}, for huts that reach further than the tent. */
    default Optional<Survey> survey(String world, int x, int z, int reach) {
        return survey(world, x, z);
    }

    /** As above, for a race's tribe when {@code rough}: a step of one block is flat, and trees are not counted. */
    default Optional<Survey> survey(String world, int x, int z, int reach, boolean rough) {
        return survey(world, x, z, reach);
    }

    /** Whether the cell waits for land that could not be read. Any other empty answer means: ask again soon. */
    boolean stuck(String world, int x, int z);

    /** The cell is decided: whatever was kept about it can go. */
    void forget(String world, int x, int z);

    /** Whether a claim or a home is within the margin. */
    Optional<Boolean> claimed(BlockSpot at, int margin);

    /** The world's spawn points; none when they cannot be read. */
    List<BlockSpot> spawns(String world);
}
