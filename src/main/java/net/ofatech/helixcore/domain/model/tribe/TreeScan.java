package net.ofatech.helixcore.domain.model.tribe;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/**
 * Says whether the wood at a spot is a whole natural tree a camp may cut. Anything in doubt is left alone. The look
 * can be spread over ticks: each step reads only so many new blocks, does a bounded amount of work, and goes on from
 * where the last one stopped. One scan looks at one tree.
 */
public final class TreeScan {

    /**
     * @param id the block's id, {@code Empty} for air
     * @param deco whether the game marked it as placed by hand
     */
    public record Block(String id, boolean deco) {}

    public record Tree(BlockSpot base, String sapling, List<Felling.Cell> cells) {}

    /**
     * @param tree the tree, or null when there is none to take
     * @param unknown whether something could not be read, so that nothing is known either way
     */
    public record Result(Tree tree, boolean unknown) {
        static final Result NONE = new Result(null, false);
        static final Result UNKNOWN = new Result(null, true);
    }

    private static final int LARGEST = 2000;
    private static final int FEWEST_LEAVES = 8;
    private static final int LEAF_REACH = 4;
    private static final int TRUNK_SPREAD = 2;
    private static final Pattern WOOD = Pattern.compile("\\*?Wood_(.+?)_(Trunk|Branch|Roots)(_.*)?");
    private static final Pattern GROUND = Pattern.compile("Soil_.*|Rubble_.*|Rock_[A-Za-z]+");

    private static final class Pause extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Pause() {
            super(null, null, false, false);
        }
    }

    private static final class Unreadable extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Unreadable() {
            super(null, null, false, false);
        }
    }

    // A block already read costs much less than a new one, but not nothing.
    static final int LOOKS_PER_READ = 2;

    private enum Phase {
        START,
        WOOD,
        ENCLOSED,
        STANDING,
        LEAVES,
        ONE_KIND,
        CELLS
    }

    private final List<TreeKind> kinds;
    private final Function<BlockSpot, Block> site;
    private final Predicate<BlockSpot> free;
    private final Predicate<BlockSpot> placed;
    private final Predicate<Plant> built;
    private final Predicate<Plant> planted;
    private boolean leaning;
    private final BlockSpot start;
    private final Map<BlockSpot, Block> read = new HashMap<>();
    private int left;
    private int looked;
    private int allowed;

    // Where the look stands. A block's turn that was cut short is taken again, so it only adds what is not there yet.
    private Phase phase = Phase.START;
    private Result result;
    private List<TreeKind> candidates;
    private final Set<BlockSpot> wood = new LinkedHashSet<>();
    private final Deque<BlockSpot> next = new ArrayDeque<>();
    private List<BlockSpot> spots;
    private int index;
    private final List<BlockSpot> standing = new ArrayList<>();
    private BlockSpot base;
    private int candidate;
    private final Map<BlockSpot, Integer> reach = new LinkedHashMap<>();
    private TreeKind kind;
    private Set<BlockSpot> leaves = Set.of();
    private final List<Felling.Cell> cells = new ArrayList<>();

    /**
     * @param site the block at a spot, or null when it cannot be read
     * @param free whether a spot is outside claims and homes and their margin
     * @param placed whether a player was seen placing something there
     * @param built whether a block is one of the camp's own walls; never cut, and only the camp's tree may touch it
     * @param planted whether the camp planted that sapling at that spot
     */
    public TreeScan(
            List<TreeKind> kinds,
            Function<BlockSpot, Block> site,
            Predicate<BlockSpot> free,
            Predicate<BlockSpot> placed,
            Predicate<Plant> built,
            Predicate<Plant> planted,
            BlockSpot start) {
        this.kinds = List.copyOf(kinds);
        this.site = site;
        this.free = free;
        this.placed = placed;
        this.built = built;
        this.planted = planted;
        this.start = start;
    }

    /** Empty while there is more to do. */
    public Optional<Result> step(int reads) {
        return step(reads, reads * LOOKS_PER_READ);
    }

    /** As {@link #step(int)}, with the most looks said too. */
    public Optional<Result> step(int reads, int looks) {
        left = reads;
        looked = 0;
        allowed = looks;
        try {
            while (result == null) {
                advance();
            }
        } catch (Pause e) {
            return Optional.empty();
        } catch (Unreadable e) {
            result = Result.UNKNOWN;
        }
        return Optional.of(result);
    }

    /** The lookups of the last step, counting blocks read before. */
    public int looked() {
        return looked;
    }

    private void advance() {
        switch (phase) {
            case START -> start();
            case WOOD -> wood();
            case ENCLOSED -> enclosed();
            case STANDING -> standing();
            case LEAVES -> leaves();
            case ONE_KIND -> oneKind();
            case CELLS -> cells();
        }
    }

    private void turn() {
        if (looked >= allowed) {
            throw new Pause();
        }
    }

    private void go(Phase to) {
        phase = to;
        index = 0;
    }

    private void start() {
        Matcher first = WOOD.matcher(at(start).id());
        candidates = first.matches()
                ? kinds.stream().filter(k -> k.woods().contains(first.group(1))).toList()
                : List.of();
        if (candidates.isEmpty()) {
            result = Result.NONE;
            return;
        }
        wood.add(start);
        next.add(start);
        go(Phase.WOOD);
    }

    // Branches often join only at a corner.
    private void wood() {
        while (!next.isEmpty()) {
            turn();
            BlockSpot spot = next.peek();
            if (at(spot).deco() || placed.test(spot)) {
                result = Result.NONE;
                return;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockSpot beside = offset(spot, dx, dy, dz);
                        if (woodOf(at(beside), candidates) && !wall(beside) && wood.add(beside)) {
                            next.add(beside);
                        }
                    }
                }
            }
            next.remove();
            if (wood.size() > LARGEST) {
                result = Result.NONE;
                return;
            }
        }
        spots = List.copyOf(wood);
        go(Phase.ENCLOSED);
    }

    private void enclosed() {
        for (; index < spots.size(); index++) {
            turn();
            for (BlockSpot beside : sides(spots.get(index))) {
                if (wood.contains(beside) || natural(name(at(beside)))) {
                    continue;
                }
                if (!wall(beside)) {
                    result = Result.NONE;
                    return;
                }
                leaning = true;
            }
        }
        go(Phase.STANDING);
    }

    private void standing() {
        for (; index < spots.size(); index++) {
            turn();
            BlockSpot spot = spots.get(index);
            if (name(at(spot)).contains("_Trunk")
                    && name(at(offset(spot, 0, -1, 0))).startsWith("Soil_")) {
                standing.add(spot);
            }
        }
        if (standing.isEmpty()) {
            result = Result.NONE;
            return;
        }
        base = Collections.min(
                standing,
                Comparator.comparingInt(BlockSpot::y)
                        .thenComparingInt(BlockSpot::x)
                        .thenComparingInt(BlockSpot::z));
        if (standing.stream()
                .anyMatch(spot ->
                        Math.abs(spot.x() - base.x()) > TRUNK_SPREAD || Math.abs(spot.z() - base.z()) > TRUNK_SPREAD)) {
            result = Result.NONE;
            return;
        }
        next.addAll(wood);
        go(Phase.LEAVES);
    }

    // For each kind in turn: the leaves near its own wood that are not also against another tree's.
    private void leaves() {
        TreeKind of = candidates.get(candidate);
        while (!next.isEmpty() && reach.size() <= LARGEST) {
            turn();
            BlockSpot spot = next.peek();
            int steps = reach.getOrDefault(spot, 0) + 1;
            if (steps <= LEAF_REACH) {
                for (BlockSpot beside : sides(spot)) {
                    Block block = at(beside);
                    if (!reach.containsKey(beside)
                            && of.leaves().contains(name(block))
                            && !wall(beside)
                            && sides(beside).stream()
                                    .noneMatch(other -> !wood.contains(other)
                                            && WOOD.matcher(at(other).id()).matches())) {
                        if (block.deco() || placed.test(beside)) {
                            result = Result.NONE;
                            return;
                        }
                        reach.put(beside, steps);
                        next.add(beside);
                    }
                }
            }
            next.remove();
        }
        if (reach.size() >= FEWEST_LEAVES && reach.size() > leaves.size()) {
            kind = of;
            leaves = new LinkedHashSet<>(reach.keySet());
        }
        reach.clear();
        next.clear();
        if (++candidate < candidates.size()) {
            next.addAll(wood);
            return;
        }
        if (kind == null || wood.size() + leaves.size() > LARGEST) {
            result = Result.NONE;
            return;
        }
        go(Phase.ONE_KIND);
    }

    private void oneKind() {
        for (; index < spots.size(); index++) {
            turn();
            if (!woodOf(at(spots.get(index)), List.of(kind))) {
                result = Result.NONE;
                return;
            }
        }
        if (leaning && standing.stream().noneMatch(spot -> planted.test(new Plant(spot, kind.sapling())))) {
            result = Result.NONE;
            return;
        }
        // Leaves first, then the wood from the top down.
        List<BlockSpot> order = new ArrayList<>(leaves);
        order.addAll(wood.stream()
                .sorted(Comparator.comparingInt(BlockSpot::y).reversed())
                .toList());
        spots = order;
        go(Phase.CELLS);
    }

    private void cells() {
        for (; index < spots.size(); index++) {
            turn();
            BlockSpot spot = spots.get(index);
            // A claim and home question costs like a read.
            if (left <= 0) {
                throw new Pause();
            }
            left--;
            if (!free.test(spot)) {
                result = Result.NONE;
                return;
            }
            cells.add(Felling.Cell.of(spot, at(spot).id()));
        }
        result = new Result(new Tree(base, kind.sapling(), List.copyOf(cells)), false);
    }

    private boolean wall(BlockSpot spot) {
        return built.test(new Plant(spot, at(spot).id()));
    }

    private Block at(BlockSpot spot) {
        looked++;
        Block block = read.get(spot);
        if (block == null) {
            if (left <= 0) {
                throw new Pause();
            }
            left--;
            block = site.apply(spot);
            if (block == null) {
                throw new Unreadable();
            }
            read.put(spot, block);
        }
        return block;
    }

    // A block's state variants carry the plain id inside a longer one.
    private static String name(Block block) {
        String id = block.id().startsWith("*") ? block.id().substring(1) : block.id();
        int state = id.indexOf("_State_");
        return state < 0 ? id : id.substring(0, state);
    }

    private static boolean woodOf(Block block, List<TreeKind> kinds) {
        Matcher wood = WOOD.matcher(block.id());
        return wood.matches() && kinds.stream().anyMatch(k -> k.woods().contains(wood.group(1)));
    }

    public static boolean isTrunk(String item) {
        return item.startsWith("Wood_") && item.contains("Trunk");
    }

    private static boolean natural(String id) {
        return id.equals("Empty")
                || id.equals("Fluid")
                || id.equals("Deco_Nest")
                || id.startsWith("Plant_") && !id.startsWith("Plant_Sapling") && !id.startsWith("Plant_Seeds")
                || GROUND.matcher(id).matches();
    }

    private static List<BlockSpot> sides(BlockSpot spot) {
        return List.of(
                offset(spot, 1, 0, 0),
                offset(spot, -1, 0, 0),
                offset(spot, 0, 1, 0),
                offset(spot, 0, -1, 0),
                offset(spot, 0, 0, 1),
                offset(spot, 0, 0, -1));
    }

    private static BlockSpot offset(BlockSpot spot, int x, int y, int z) {
        return new BlockSpot(spot.world(), spot.x() + x, spot.y() + y, spot.z() + z);
    }
}
