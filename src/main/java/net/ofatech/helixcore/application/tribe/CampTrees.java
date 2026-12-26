package net.ofatech.helixcore.application.tribe;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Piece;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TreeScan;
import net.ofatech.helixcore.domain.ports.CampWoods;

/**
 * Finds a camp's trees on loaded land, a slice at a time. All camps of a world share the block reads of one tick. While
 * claims cannot be read nothing is told. Each world calls it on its own thread.
 */
public final class CampTrees implements CampWoods {

    public static final int READS = 512;
    static final int RING_AGAIN = 9000;
    // A look left alone for longer starts again: players may have built there since.
    static final int STALE = 6000;
    // How often the plots' trees are told before the plots are looked at again.
    private static final int USES = 20;

    private static final class Tick {
        private long count;
        private int left;
    }

    private static final class Slice {
        private long at;
        private int next;
        private TreeScan scan;
    }

    private static final class Plots {
        private final Slice slice = new Slice();
        private final Set<BlockSpot> seen = new HashSet<>();
        private final List<Tree> trees = new ArrayList<>();
        private int[] tops;
        private boolean done;
        // Something could not be read, so this look can tell nothing.
        private boolean unknown;
        private int uses;
    }

    private static final class Ring {
        private final Slice slice = new Slice();
        private long restUntil;
    }

    private record Looking(UUID camp, BlockSpot base) {}

    private final Function<BlockSpot, TreeScan.Block> blocks;
    private final Surveyor.Tops tops;
    private final List<TreeKind> kinds;
    private final Predicate<BlockSpot> free;
    private final BooleanSupplier claimsUnreadable;
    private final Supplier<List<Piece>> design;
    private final IntSupplier radius;
    private final Map<String, Tick> worlds = new HashMap<>();
    private final Map<UUID, Plots> plots = new HashMap<>();
    private final Map<UUID, Ring> rings = new HashMap<>();
    private final Map<Looking, Slice> looks = new HashMap<>();
    // Of the call in progress.
    private int left;
    private List<int[]> ring = List.of();
    private int ringRadius;

    public CampTrees(
            Function<BlockSpot, TreeScan.Block> blocks,
            Surveyor.Tops tops,
            List<TreeKind> kinds,
            Predicate<BlockSpot> free,
            BooleanSupplier claimsUnreadable,
            Supplier<List<Piece>> design,
            IntSupplier radius) {
        this.blocks = blocks;
        this.tops = tops;
        this.kinds = List.copyOf(kinds);
        this.free = free;
        this.claimsUnreadable = claimsUnreadable;
        this.design = design;
        this.radius = radius;
    }

    @Override
    public synchronized void tick(String world) {
        Tick tick = worlds.computeIfAbsent(world, key -> new Tick());
        tick.count++;
        tick.left = READS;
    }

    @Override
    public synchronized void forget(UUID camp) {
        plots.remove(camp);
        rings.remove(camp);
        looks.keySet().removeIf(looking -> looking.camp().equals(camp));
    }

    @Override
    public synchronized Optional<List<Tree>> onPlots(Camp camp) {
        if (claimsUnreadable.getAsBoolean()) {
            return Optional.empty();
        }
        BlockSpot centre = camp.centre();
        List<int[]> columns = Surveyor.plots();
        // A block more or less on top of a column: something grew, fell or was built there.
        int[] now = new int[columns.size()];
        for (int i = 0; i < now.length; i++) {
            OptionalInt top = tops.top(centre.world(), centre.x() + columns.get(i)[0], centre.z() + columns.get(i)[1]);
            if (top.isEmpty()) {
                return Optional.empty();
            }
            now[i] = top.getAsInt();
        }
        Tick tick = worlds.get(centre.world());
        if (tick == null) {
            return Optional.empty();
        }
        Plots look = plots.get(camp.id());
        if (look == null
                || !Arrays.equals(look.tops, now)
                || (look.done ? look.uses >= USES : tick.count - look.slice.at > STALE)) {
            look = new Plots();
            look.tops = now;
            plots.put(camp.id(), look);
        }
        look.slice.at = tick.count;
        if (!look.done) {
            left = tick.left;
            look.done = read(camp, columns, look);
            tick.left = left;
            if (look.unknown) {
                plots.remove(camp.id());
            }
            if (!look.done) {
                return Optional.empty();
            }
        }
        look.uses++;
        List<Tree> standing = new ArrayList<>();
        for (Tree tree : look.trees) {
            TreeScan.Block base = blocks.apply(tree.base());
            if (base == null) {
                return Optional.empty();
            }
            if (base.id().contains("_Trunk")) {
                standing.add(tree);
            }
        }
        return Optional.of(standing);
    }

    @Override
    public synchronized Optional<BlockSpot> find(Camp camp) {
        List<BlockSpot> known = camp.work().trees();
        Tick tick = worlds.get(camp.centre().world());
        if (claimsUnreadable.getAsBoolean() || tick == null || known.size() >= CampLife.MOST_TREES) {
            return Optional.empty();
        }
        Ring search = rings.computeIfAbsent(camp.id(), key -> new Ring());
        Slice slice = search.slice;
        if (tick.count < search.restUntil) {
            return Optional.empty();
        }
        if (tick.count - slice.at > STALE) {
            slice.scan = null;
        }
        slice.at = tick.count;
        // Half of the reads at most, so that a second look still gets its turn.
        int share = Math.min(tick.left, READS / 2);
        left = share;
        Optional<BlockSpot> found = Optional.empty();
        List<int[]> around = ring();
        while (found.isEmpty() && left > 0 && slice.next < around.size()) {
            if (slice.scan == null) {
                int x = camp.centre().x() + around.get(slice.next)[0];
                int z = camp.centre().z() + around.get(slice.next)[1];
                Columns.Column column = column(camp.centre().world(), x, z);
                BlockSpot base = column == null ? null : trunkAt(camp.centre().world(), x, z, column);
                if (base == null || known.contains(base)) {
                    slice.next++;
                    continue;
                }
                slice.scan = scan(camp, base);
            }
            Optional<TreeScan.Result> result = slice.scan.step(Math.max(left, 1));
            if (result.isEmpty()) {
                break;
            }
            slice.scan = null;
            slice.next++;
            found = Optional.ofNullable(result.get().tree())
                    .map(TreeScan.Tree::base)
                    .filter(base -> !known.contains(base));
        }
        if (slice.next >= around.size()) {
            slice.next = 0;
            search.restUntil = tick.count + RING_AGAIN;
        }
        tick.left -= share - Math.max(left, 0);
        return found;
    }

    @Override
    public synchronized Optional<Optional<Tree>> look(Camp camp, BlockSpot base) {
        Tick tick = worlds.get(camp.centre().world());
        if (claimsUnreadable.getAsBoolean() || tick == null || tick.left <= 0) {
            return Optional.empty();
        }
        Looking key = new Looking(camp.id(), base);
        Slice slice = looks.get(key);
        if (slice == null || tick.count - slice.at > STALE) {
            slice = new Slice();
            slice.scan = scan(camp, base);
            looks.put(key, slice);
        }
        slice.at = tick.count;
        left = tick.left;
        Optional<TreeScan.Result> result = slice.scan.step(left);
        tick.left = left;
        if (result.isEmpty()) {
            return Optional.empty();
        }
        looks.remove(key);
        return result.get().unknown()
                ? Optional.empty()
                : Optional.of(Optional.ofNullable(result.get().tree()).map(CampTrees::tree));
    }

    // False while there is more of the plots to read, or when something there cannot be read.
    private boolean read(Camp camp, List<int[]> columns, Plots look) {
        while (look.slice.next < columns.size()) {
            if (left <= 0) {
                return false;
            }
            if (look.slice.scan == null) {
                int x = camp.centre().x() + columns.get(look.slice.next)[0];
                int z = camp.centre().z() + columns.get(look.slice.next)[1];
                Columns.Column column = column(camp.centre().world(), x, z);
                if (column == null) {
                    look.unknown = true;
                    return false;
                }
                BlockSpot base = trunkAt(camp.centre().world(), x, z, column);
                if (base == null || look.seen.contains(base)) {
                    look.slice.next++;
                    continue;
                }
                look.slice.scan = scan(camp, base);
            }
            Optional<TreeScan.Result> result = look.slice.scan.step(Math.max(left, 1));
            if (result.isEmpty()) {
                return false;
            }
            look.slice.scan = null;
            look.slice.next++;
            if (result.get().unknown()) {
                look.unknown = true;
                return false;
            }
            TreeScan.Tree tree = result.get().tree();
            if (tree != null && !look.seen.contains(tree.base())) {
                look.trees.add(tree(tree));
                tree.cells().stream().map(Felling.Cell::at).forEach(look.seen::add);
            }
        }
        return true;
    }

    // Null when it cannot be read.
    private Columns.Column column(String world, int x, int z) {
        OptionalInt top = tops.top(world, x, z);
        return top.isEmpty() ? null : Columns.read(this::counted, world, x, z, top.getAsInt());
    }

    // Null when no trunk stands on soil in that column.
    private static BlockSpot trunkAt(String world, int x, int z, Columns.Column column) {
        return !column.above().contains("_Trunk") || !column.soil().startsWith("Soil_")
                ? null
                : new BlockSpot(world, x, column.ground() + 1, z);
    }

    private TreeScan.Block counted(BlockSpot at) {
        left--;
        return blocks.apply(at);
    }

    private TreeScan scan(Camp camp, BlockSpot base) {
        Set<Plant> walls = Builder.walls(camp, design.get());
        return new TreeScan(
                kinds,
                this::counted,
                at -> {
                    left--;
                    return free.test(at);
                },
                camp.placed()::contains,
                walls::contains,
                camp.plants()::contains,
                base);
    }

    private static Tree tree(TreeScan.Tree tree) {
        return new Tree(tree.base(), tree.sapling(), tree.cells());
    }

    // Every column within the radius, nearest first.
    private List<int[]> ring() {
        int reach = radius.getAsInt();
        if (reach != ringRadius) {
            ring = Surveyor.ring(reach);
            ringRadius = reach;
        }
        return ring;
    }
}
