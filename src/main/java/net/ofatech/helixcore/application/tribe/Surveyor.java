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
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TreeScan;
import net.ofatech.helixcore.domain.ports.TribeLand;

/**
 * Looks at the land of a waiting cell, a slice at a time. All cells of a world share the reads of one tick. A look that
 * meets a block it cannot read is dropped and its cell waits; one left alone for long starts again, because players may
 * have built there since. Each world calls it on its own thread.
 */
public final class Surveyor {

    /** Where to start looking down a column: the game's highest block there, nothing when the land is not loaded. */
    public interface Tops {
        OptionalInt top(String world, int x, int z);
    }

    static final int WAIT = 200;
    static final int STALE = 100;
    static final int DEEPEST = Columns.DEEPEST;

    private static final class Tick {
        private long count;
    }

    private static final class Look {
        private long at;
        private long notBefore;
        private int reach;
        private int checked;
        private int next;
        private Integer level;
        private boolean soil = true;
        private boolean flat = true;
        private boolean water;
        private int trees;
        private boolean rough;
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
    private final TickBudget budget;
    private final IntSupplier enough;
    private final Map<BlockSpot, Look> surveys = new HashMap<>();
    private final Map<BlockSpot, Look> planting = new HashMap<>();
    private final Map<String, Tick> worlds = new HashMap<>();
    // Of the call in progress: the reads left, and whether it met something it could not read.
    private int left;
    private int lookups;
    private boolean unreadable;
    private List<int[]> ring = List.of();
    private int ringRadius;

    public Surveyor(
            Function<BlockSpot, TreeScan.Block> blocks,
            Tops tops,
            List<TreeKind> kinds,
            Predicate<BlockSpot> free,
            BooleanSupplier claimsUnreadable,
            IntSupplier radius,
            IntSupplier enough,
            TickBudget budget) {
        this.blocks = blocks;
        this.tops = tops;
        this.kinds = List.copyOf(kinds);
        this.free = free;
        this.claimsUnreadable = claimsUnreadable;
        this.radius = radius;
        this.budget = budget;
        this.enough = enough;
    }

    /** A new tick of the world: its reads are there again. */
    public synchronized void tick(String world) {
        Tick tick = worlds.computeIfAbsent(world, key -> new Tick());
        tick.count++;
    }

    /** Whether the cell waits for land that could not be read. */
    public synchronized boolean stuck(String world, int x, int z) {
        BlockSpot spot = new BlockSpot(world, x, 0, z);
        long now = worlds.containsKey(world) ? worlds.get(world).count : 0;
        return Stream.of(surveys.get(spot), planting.get(spot)).anyMatch(look -> look != null && look.notBefore > now);
    }

    public synchronized void forget(String world, int x, int z) {
        BlockSpot spot = new BlockSpot(world, x, 0, z);
        surveys.remove(spot);
        planting.remove(spot);
    }

    synchronized int looks() {
        return surveys.size() + planting.size();
    }

    /** The wild plants on both hut plots; empty until all of both has been read. */
    public synchronized Optional<List<Plant>> plants(String world, int x, int z) {
        BlockSpot spot = new BlockSpot(world, x, 0, z);
        return slice(planting, spot, look -> {
            look.reach = Hut.reach(List.of());
            return plants(look, world, x, z);
        });
    }

    /** Empty until done. Ends early once the land is known to be unfit. */
    public synchronized Optional<TribeLand.Survey> survey(String world, int x, int z) {
        return survey(world, x, z, Hut.reach(List.of()));
    }

    /** As {@link #survey(String, int, int)}, for huts that reach this far from their plot's middle. */
    public synchronized Optional<TribeLand.Survey> survey(String world, int x, int z, int reach) {
        return survey(world, x, z, reach, false);
    }

    /** A rough look takes ground a block higher or lower as flat, and counts no trees. */
    public synchronized Optional<TribeLand.Survey> survey(String world, int x, int z, int reach, boolean rough) {
        if (claimsUnreadable.getAsBoolean()) {
            return Optional.empty();
        }
        BlockSpot spot = new BlockSpot(world, x, 0, z);
        Look begun = surveys.get(spot);
        if (begun != null && begun.reach != 0 && (begun.reach != reach || begun.rough != rough)) {
            surveys.remove(spot);
        }
        return slice(surveys, spot, look -> {
            look.reach = reach;
            look.rough = rough;
            return survey(look, world, x, z);
        });
    }

    private <T> Optional<T> slice(Map<BlockSpot, Look> looks, BlockSpot spot, Function<Look, Optional<T>> work) {
        Tick tick = worlds.get(spot.world());
        Look look = looks.get(spot);
        if (tick == null || look != null && tick.count < look.notBefore) {
            return Optional.empty();
        }
        TickBudget.Grant grant = budget.take(spot.world(), TickBudget.User.SURVEY);
        if (grant.reads <= 0 || grant.looks <= 0) {
            budget.spent(spot.world(), TickBudget.User.SURVEY, grant);
            return Optional.empty();
        }
        if (look == null || look.notBefore > 0 || tick.count - look.at > STALE) {
            look = new Look();
            looks.put(spot, look);
        }
        look.at = tick.count;
        left = grant.reads;
        lookups = grant.looks;
        unreadable = false;
        Optional<T> done;
        try {
            done = work.apply(look);
        } finally {
            grant.reads = left;
            grant.looks = lookups;
            budget.spent(spot.world(), TickBudget.User.SURVEY, grant);
        }
        if (done.isPresent()) {
            looks.remove(spot);
        } else if (unreadable) {
            Look waiting = new Look();
            waiting.notBefore = tick.count + WAIT;
            looks.put(spot, waiting);
        }
        return done;
    }

    private Optional<List<Plant>> plants(Look look, String world, int x, int z) {
        for (List<int[]> plots = plots(look.reach, Hut.CAMP_PLOTS); look.next < plots.size(); look.next++) {
            int[] at = plots.get(look.next);
            Columns.Column column = column(world, x + at[0], z + at[1]);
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
        return Optional.of(List.copyOf(look.plants));
    }

    private Optional<TribeLand.Survey> survey(Look look, String world, int x, int z) {
        if (look.level == null) {
            Columns.Column centre = column(world, x, z);
            if (centre == null) {
                return Optional.empty();
            }
            look.level = centre.ground();
        }
        List<int[]> plots = plots(look.reach, Hut.CAMP_PLOTS);
        for (; look.next < plots.size() && look.soil && look.flat && !look.water; look.next++) {
            int[] at = plots.get(look.next);
            Columns.Column column = column(world, x + at[0], z + at[1]);
            if (column == null) {
                return Optional.empty();
            }
            judge(look, column);
        }
        int needed = look.rough ? 0 : enough.getAsInt();
        if (look.soil && look.flat && !look.water) {
            List<int[]> around = ring();
            for (; look.next - plots.size() < around.size() && look.trees < needed; look.next++) {
                int[] at = around.get(look.next - plots.size());
                if (!tree(look, world, x + at[0], z + at[1])) {
                    return Optional.empty();
                }
            }
            // The plots once more: a player may have built on them while the trees were looked for.
            for (;
                    look.trees >= needed && look.checked < plots.size() && look.soil && look.flat && !look.water;
                    look.checked++) {
                int[] at = plots.get(look.checked);
                Columns.Column column = column(world, x + at[0], z + at[1]);
                if (column == null) {
                    return Optional.empty();
                }
                judge(look, column);
            }
        }
        return Optional.of(new TribeLand.Survey(look.level + 1, look.soil, look.flat, look.water, look.trees));
    }

    private static void judge(Look look, Columns.Column column) {
        look.soil = column.soil().startsWith("Soil_") && !column.placed();
        look.flat = Math.abs(column.ground() - look.level) <= (look.rough ? 1 : 0);
        look.water = column.above().equals("Fluid");
    }

    // False when the column has to be looked at again later.
    private boolean tree(Look look, String world, int x, int z) {
        if (look.scan == null) {
            Columns.Column column = column(world, x, z);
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
                    at -> {
                        left--;
                        return free.test(at);
                    },
                    at -> false,
                    plant -> false,
                    plant -> false,
                    base);
        }
        Optional<TreeScan.Result> result = Optional.empty();
        if (left > 0 && lookups > 0) {
            try {
                result = look.scan.step(left, lookups);
            } finally {
                lookups -= look.scan.looked();
            }
        }
        if (result.isEmpty()) {
            return false;
        }
        look.scan = null;
        if (result.get().unknown()) {
            unreadable = true;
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
    private Columns.Column column(String world, int x, int z) {
        if (left <= 0 || lookups <= 0) {
            return null;
        }
        OptionalInt top = tops.top(world, x, z);
        if (top.isEmpty()) {
            unreadable = true;
            return null;
        }
        return Columns.read(
                at -> {
                    lookups--;
                    return block(at);
                },
                world,
                x,
                z,
                top.getAsInt());
    }

    private TreeScan.Block block(BlockSpot spot) {
        left--;
        TreeScan.Block block = blocks.apply(spot);
        unreadable |= block == null;
        return block;
    }

    static List<int[]> plots() {
        return plots(Hut.reach(List.of()), Hut.CAMP_PLOTS);
    }

    static List<int[]> plots(int reach) {
        return plots(reach, Hut.PLOTS);
    }

    /** The columns of the first {@code count} plots. */
    static List<int[]> plots(int reach, int count) {
        BlockSpot nowhere = new BlockSpot("plot", 0, 0, 0);
        List<int[]> columns = new ArrayList<>();
        for (int plot = 0; plot < count; plot++) {
            BlockSpot middle = Hut.middle(nowhere, plot, reach);
            for (int x = -reach; x <= reach; x++) {
                for (int z = -reach; z <= reach; z++) {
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
            ring = ring(reach);
            ringRadius = reach;
        }
        return ring;
    }

    static List<int[]> ring(int reach) {
        List<int[]> columns = new ArrayList<>();
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                if (x * x + z * z <= reach * reach) {
                    columns.add(new int[] {x, z});
                }
            }
        }
        columns.sort(Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
        return columns;
    }
}
