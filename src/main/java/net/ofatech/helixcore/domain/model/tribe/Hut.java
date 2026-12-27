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
 * @param was the design being rebuilt over, while an upgrade is unfinished; null otherwise
 */
public record Hut(int plot, int layers, int paid, int done, boolean begun, String prefab, String was) {

    public static final int PLOTS = 4;
    /** A town builds on the four corners too. */
    public static final int TOWN_PLOTS = 8;
    /** A camp that is no village builds on the first two. */
    public static final int CAMP_PLOTS = 2;

    private static final int REACH = 5;

    public Hut {
        // Camps saved before huts named their design all built the tent.
        prefab = prefab == null ? "" : prefab;
    }

    public Hut(int plot, int layers, int paid, int done, boolean begun, String prefab) {
        this(plot, layers, paid, done, begun, prefab, null);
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

    /**
     * East and west of the camp's centre, then north and south, then the four corners; further out for a wider design.
     * North and south lie so far out that no hut there touches an east or west one.
     */
    public static BlockSpot middle(BlockSpot centre, int plot, int reach) {
        int side = plot % 2 == 0 ? 1 : -1;
        if (plot >= PLOTS) {
            return new BlockSpot(
                    centre.world(),
                    centre.x() + side * (2 * reach + 3),
                    centre.y(),
                    centre.z() + (plot < PLOTS + CAMP_PLOTS ? -1 : 1) * (2 * reach + 1));
        }
        return plot < CAMP_PLOTS
                ? new BlockSpot(centre.world(), centre.x() + side * (reach + 2), centre.y(), centre.z())
                : new BlockSpot(centre.world(), centre.x(), centre.y(), centre.z() - side * (2 * reach + 1));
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
