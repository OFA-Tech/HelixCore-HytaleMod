package net.ofatech.helixcore.application.tribe;

import java.util.function.Function;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.TreeScan;

/** A column of loaded land, followed down from its highest block to its ground. */
final class Columns {

    // How far down a column is followed.
    static final int DEEPEST = 48;
    private static final Pattern OVER_GROUND =
            Pattern.compile("Empty|Fluid|Deco_Nest|Plant_.*|\\*?Wood_.+?_(Trunk|Branch|Roots)(_.*)?");

    /**
     * @param soil the ground's block, empty when none is within reach
     * @param above the block right over the ground
     * @param placed whether anything on the way down was placed by hand
     */
    record Column(int ground, String soil, String above, boolean placed) {}

    private Columns() {}

    /** Null when something in it cannot be read. */
    static Column read(Function<BlockSpot, TreeScan.Block> blocks, String world, int x, int z, int top) {
        String above = null;
        boolean placed = false;
        for (int y = top; y > top - DEEPEST; y--) {
            TreeScan.Block block = blocks.apply(new BlockSpot(world, x, y, z));
            if (block == null) {
                return null;
            }
            String id = name(block);
            if (!OVER_GROUND.matcher(id).matches()) {
                if (above == null) {
                    TreeScan.Block over = blocks.apply(new BlockSpot(world, x, y + 1, z));
                    above = over == null ? null : name(over);
                }
                return above == null ? null : new Column(y, id, above, placed);
            }
            placed |= block.deco();
            above = id;
        }
        // No ground within reach: not soil, and no tree.
        return new Column(top - DEEPEST, "", "", placed);
    }

    private static String name(TreeScan.Block block) {
        return block.id().startsWith("*") ? block.id().substring(1) : block.id();
    }
}
