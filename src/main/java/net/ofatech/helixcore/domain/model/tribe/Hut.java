package net.ofatech.helixcore.domain.model.tribe;

import java.util.List;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/**
 * A hut on one of a camp's plots.
 *
 * @param layers how many its design had when it was planned
 * @param paid layers the camp has paid wood for
 * @param done layers that stand
 * @param begun a block of it has been placed, even if it is gone again
 */
public record Hut(int plot, int layers, int paid, int done, boolean begun) {

    public static final int PLOTS = 2;
    private static final int OUT = 7;

    public Hut(int plot, int layers, int paid, int done) {
        this(plot, layers, paid, done, done > 0);
    }

    public boolean finished() {
        return done >= layers;
    }

    /** The two plots lie east and west of the camp's centre. */
    public static BlockSpot middle(BlockSpot centre, int plot) {
        return new BlockSpot(centre.world(), centre.x() + (plot == 0 ? OUT : -OUT), centre.y(), centre.z());
    }

    public static List<BlockSpot> spots(BlockSpot centre, int plot, List<Piece> design) {
        BlockSpot middle = middle(centre, plot);
        return design.stream()
                .map(piece -> new BlockSpot(
                        middle.world(), middle.x() + piece.x(), middle.y() + piece.y(), middle.z() + piece.z()))
                .toList();
    }
}
