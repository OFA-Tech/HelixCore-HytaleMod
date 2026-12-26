package net.ofatech.helixcore.domain.model.tribe;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/**
 * A tree a camp took, and what it owes the land for it.
 *
 * @param sapling what goes on the base once the tree is down, or null when nothing goes back
 * @param cells the blocks to take, in the order to take them
 * @param age how long the camp has run since it was closed
 * @param unsure the server started again, so the world may hold less than this says was taken
 * @param forHut it stands on a plot: the hut pays what it owes, so no sapling goes back while that hut is being built
 * @param counted it was closed once and is looked at again after a restart, so its merit and news are spent
 */
public record Felling(
        BlockSpot base,
        String sapling,
        List<Cell> cells,
        Duration age,
        boolean unsure,
        boolean forHut,
        boolean counted) {

    public Felling(BlockSpot base, String sapling, List<Cell> cells, Duration age, boolean unsure, boolean forHut) {
        this(base, sapling, cells, age, unsure, forHut, false);
    }

    /**
     * @param got what the camp's store received for it
     * @param done whether it is off the list, taken by the camp or already gone
     */
    public record Cell(BlockSpot at, String block, Map<String, Integer> got, boolean done) {

        public Cell {
            Guard.notNull(at, "at");
            Guard.notNull(block, "block");
            got = Map.copyOf(got);
        }

        public static Cell of(BlockSpot at, String block) {
            return new Cell(at, block, Map.of(), false);
        }
    }

    public Felling {
        Guard.notNull(base, "base");
        Guard.notNull(age, "age");
        cells = List.copyOf(cells);
    }
}
