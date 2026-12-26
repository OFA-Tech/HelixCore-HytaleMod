package net.ofatech.helixcore.application.tribe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TreeScan;
import net.ofatech.helixcore.domain.ports.TribeLand;

/**
 * Looks at the land of a waiting cell, a slice at a time. All cells share the reads of one tick. A block that cannot be
 * read gives no answer, and the look goes on from the same place later. Call it on the thread of the land's world.
 */
public final class Surveyor {

    /** Where to start looking down a column: the game's highest block there, nothing when the land is not loaded. */
    public interface Tops {
        OptionalInt top(String world, int x, int z);
    }

    public static final int READS = 512;
    // How far down a column is followed to its ground.
    static final int DEEPEST = 48;
    private static final int HALF_PLOT = 4;
    private static final Pattern OVER_GROUND =
            Pattern.compile("Empty|Fluid|Deco_Nest|Plant_.*|\\*?Wood_.+?_(Trunk|Branch|Roots)(_.*)?");

    private record Column(int ground, String soil, String above) {}

    private static final class Look {
        private int next;
        private Integer level;
        private boolean soil = true;
        private boolean flat = true;
        private boolean water;
        private int trees;
        private final Set<BlockSpot> seen = new HashSet<>();
        private TreeScan scan;
        private final List<Plant> plants = new ArrayList<>();
    }

    private final Function<BlockSpot, TreeScan.Block> blocks;
    private final Tops tops;
    private final List<TreeKind> kinds;
    private final Predicate<BlockSpot> free;
    private final BooleanSupplier claimsUnreadable;
    private final IntSupplier radius;
    private final IntSupplier enough;
    private final Map<BlockSpot, Look> surveys = new HashMap<>();
    private final Map<BlockSpot, Look> planting = new HashMap<>();
    private int left;
    private List<int[]> ring = List.of();
    private int ringRadius;

    public Surveyor(
            Function<BlockSpot, TreeScan.Block> blocks,
            Tops tops,
            List<TreeKind> kinds,
            Predicate<BlockSpot> free,
            BooleanSupplier claimsUnreadable,
            IntSupplier radius,
            IntSupplier enough) {
        this.blocks = blocks;
        this.tops = tops;
        this.kinds = List.copyOf(kinds);
        this.free = free;
        this.claimsUnreadable = claimsUnreadable;
        this.radius = radius;
        this.enough = enough;
    }

    /** A new tick: the reads are there again. */
    public void tick() {
        left = READS;
    }

    /** The wild plants on both hut plots; empty until all of both has been read. */
    public Optional<List<Plant>> plants(String world, int x, int z) {
        BlockSpot spot = new BlockSpot(world, x, 0, z);
        Look look = planting.computeIfAbsent(spot, key -> new Look());
        for (List<int[]> plots = plots(); look.next < plots.size(); look.next++) {
            int[] at = plots.get(look.next);
            Column column = column(world, x + at[0], z + at[1]);
            if (column == null) {
                return Optional.empty();
            }
            String above = column.above();
            if (above.startsWith("Plant_")
                    && !above.startsWith("Plant_Sapling")
                    && !above.startsWith("Plant_Seeds")
                    && !above.startsWith("Plant_Leaves")) {
                look.plants.add(new Plant(new BlockSpot(world, x + at[0], column.ground() + 1, z + at[1]), above));
            }
        }
        planting.remove(spot);
        return Optional.of(List.copyOf(look.plants));
    }

    /** Empty until done. Ends early once the land is known to be unfit. */
    public Optional<TribeLand.Survey> survey(String world, int x, int z) {
        if (claimsUnreadable.getAsBoolean()) {
            return Optional.empty();
        }
        BlockSpot spot = new BlockSpot(world, x, 0, z);
        Look look = surveys.computeIfAbsent(spot, key -> new Look());
        if (look.level == null) {
            Column centre = column(world, x, z);
            if (centre == null) {
                return Optional.empty();
            }
            look.level = centre.ground();
        }
        List<int[]> plots = plots();
        for (; look.next < plots.size() && look.soil && look.flat && !look.water; look.next++) {
            int[] at = plots.get(look.next);
            Column column = column(world, x + at[0], z + at[1]);
            if (column == null) {
                return Optional.empty();
            }
            look.soil = column.soil().startsWith("Soil_");
            look.flat = column.ground() == look.level;
            look.water = column.above().equals("Fluid");
        }
        if (look.soil && look.flat && !look.water) {
            List<int[]> around = ring();
            for (; look.next - plots.size() < around.size() && look.trees < enough.getAsInt(); look.next++) {
                int[] at = around.get(look.next - plots.size());
                if (!tree(look, world, x + at[0], z + at[1])) {
                    return Optional.empty();
                }
            }
        }
        surveys.remove(spot);
        return Optional.of(new TribeLand.Survey(look.level + 1, look.soil, look.flat, look.water, look.trees));
    }

    // False when the column has to be looked at again later.
    private boolean tree(Look look, String world, int x, int z) {
        if (look.scan == null) {
            Column column = column(world, x, z);
            if (column == null) {
                return false;
            }
            BlockSpot base = new BlockSpot(world, x, column.ground() + 1, z);
            if (!column.above().contains("_Trunk") || !column.soil().startsWith("Soil_") || look.seen.contains(base)) {
                return true;
            }
            look.scan = new TreeScan(
                    kinds,
                    at -> {
                        left--;
                        return blocks.apply(at);
                    },
                    free,
                    at -> false,
                    plant -> false,
                    plant -> false,
                    base);
        }
        Optional<TreeScan.Result> result = left > 0 ? look.scan.step(left) : Optional.empty();
        if (result.isEmpty()) {
            return false;
        }
        look.scan = null;
        if (result.get().unknown()) {
            return false;
        }
        TreeScan.Tree tree = result.get().tree();
        if (tree != null) {
            look.trees++;
            tree.cells().stream().map(Felling.Cell::at).forEach(look.seen::add);
        }
        return true;
    }

    // Null when the tick's reads are spent or something cannot be read.
    private Column column(String world, int x, int z) {
        if (left <= 0) {
            return null;
        }
        OptionalInt top = tops.top(world, x, z);
        if (top.isEmpty()) {
            return null;
        }
        String above = null;
        for (int y = top.getAsInt(); y > top.getAsInt() - DEEPEST; y--) {
            String id = read(new BlockSpot(world, x, y, z));
            if (id == null) {
                return null;
            }
            if (!OVER_GROUND.matcher(id).matches()) {
                if (above == null) {
                    above = read(new BlockSpot(world, x, y + 1, z));
                }
                return above == null ? null : new Column(y, id, above);
            }
            above = id;
        }
        // No ground within reach: not soil, and no tree.
        return new Column(top.getAsInt() - DEEPEST, "", "");
    }

    private String read(BlockSpot spot) {
        left--;
        TreeScan.Block block = blocks.apply(spot);
        if (block == null) {
            return null;
        }
        return block.id().startsWith("*") ? block.id().substring(1) : block.id();
    }

    private static List<int[]> plots() {
        BlockSpot nowhere = new BlockSpot("plot", 0, 0, 0);
        List<int[]> columns = new ArrayList<>();
        for (int plot = 0; plot < Hut.PLOTS; plot++) {
            BlockSpot middle = Hut.middle(nowhere, plot);
            for (int x = -HALF_PLOT; x <= HALF_PLOT; x++) {
                for (int z = -HALF_PLOT; z <= HALF_PLOT; z++) {
                    columns.add(new int[] {middle.x() + x, middle.z() + z});
                }
            }
        }
        return columns;
    }

    // Every column within the radius, nearest first.
    private List<int[]> ring() {
        int reach = radius.getAsInt();
        if (reach != ringRadius) {
            List<int[]> columns = new ArrayList<>();
            for (int x = -reach; x <= reach; x++) {
                for (int z = -reach; z <= reach; z++) {
                    if (x * x + z * z <= reach * reach) {
                        columns.add(new int[] {x, z});
                    }
                }
            }
            columns.sort(Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
            ring = columns;
            ringRadius = reach;
        }
        return ring;
    }
}
