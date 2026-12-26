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
 * @param prefab the design it was planned with; empty for the built-in Trork tent
 */
public record Hut(int plot, int layers, int paid, int done, boolean begun, String prefab) {

    public static final int PLOTS = 2;
    private static final int REACH = 5;

    public Hut {
        // Camps saved before huts named their design all built the tent.
        prefab = prefab == null ? "" : prefab;
    }

    public Hut(int plot, int layers, int paid, int done, boolean begun) {
        this(plot, layers, paid, done, begun, "");
    }

    public Hut(int plot, int layers, int paid, int done) {
        this(plot, layers, paid, done, done > 0);
    }

    public boolean finished() {
        return done >= layers;
    }

    /** How far from its middle a plot is kept clear for a design: never less than the tent needs. */
    public static int reach(List<Piece> design) {
        return design.stream()
                .mapToInt(piece -> Math.max(Math.abs(piece.x()), Math.abs(piece.z())))
                .reduce(REACH, Math::max);
    }

    /** The two plots lie east and west of the camp's centre, further out for a wider design. */
    public static BlockSpot middle(BlockSpot centre, int plot, int reach) {
        int out = reach + 2;
        return new BlockSpot(centre.world(), centre.x() + (plot == 0 ? out : -out), centre.y(), centre.z());
    }

    public static List<BlockSpot> spots(BlockSpot centre, int plot, List<Piece> design) {
        return spots(centre, plot, design, reach(design));
    }

    /** For some of a design's pieces: {@code reach} is the whole design's. */
    public static List<BlockSpot> spots(BlockSpot centre, int plot, List<Piece> pieces, int reach) {
        BlockSpot middle = middle(centre, plot, reach);
        return pieces.stream()
                .map(piece -> new BlockSpot(
                        middle.world(), middle.x() + piece.x(), middle.y() + piece.y(), middle.z() + piece.z()))
                .toList();
    }
}
