package net.ofatech.helixcore.application.action;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.action.ConstructBlock;
import net.ofatech.helixcore.domain.ports.ConstructStore;

/**
 * The conjured blocks still standing. A construct only ever fills empty space, and when its time is up only the
 * blocks that are still its own are taken away, so it can neither destroy nor leave anything behind that a player
 * changed.
 */
public final class Constructs<W> {

    /** What the ledger needs of the worlds. A block that is {@code null} is empty space. */
    public interface Ground<W> {
        /** The world of this name, or {@code null} while it is not there. */
        W world(String name);

        String name(W world);

        boolean has(String blockId);

        /** Puts {@code block} where {@code expected} stands. Must run on the world's thread. */
        boolean swap(W world, int x, int y, int z, String expected, String block);

        boolean loaded(W world, int x, int y, int z);

        /** Places a player's block if ControlCore allows it. Must run on the world's thread. */
        Result<Void> put(W world, PlayerId player, int x, int y, int z, String blockId);

        /** Runs the task on the world's thread in a later tick. */
        void later(W world, Runnable task);

        /** Runs the task on the world's thread; throws if the world takes no more work. */
        void run(W world, Runnable task);
    }

    private record Placed<W>(W world, int x, int y, int z, String name, long until) {}

    private record Order<W>(W world, PlayerId player, String blockId, long until, Consumer<Text> refused) {}

    private static final Set<String> NOT_A_REFUSAL = Set.of("Blocks.NoRoom", "Blocks.NotLoaded");

    private static final long GONE_AFTER_MILLIS = 7L * 24 * 60 * 60 * 1000;

    private final Queue<Placed<W>> placed = new ConcurrentLinkedQueue<>();
    // Read back from the file, until their world is there to take them from.
    private final Queue<ConstructBlock> waiting = new ConcurrentLinkedQueue<>();
    // Blocks a world has been asked to take, and those it could not: both stay in the list above until gone.
    private final Set<Placed<W>> going = ConcurrentHashMap.newKeySet();
    private final Set<Placed<W>> stuck = ConcurrentHashMap.newKeySet();
    private final Ground<W> ground;
    // Where the blocks still standing are written, so a crash does not leave them in the world for ever.
    private final ConstructStore store;
    private volatile boolean changed;
    private volatile boolean stopped;
    private final Clock clock;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param store where the blocks still standing are kept between runs; null keeps them in memory only
     */
    public Constructs(Clock clock, BiConsumer<String, Throwable> errors, ConstructStore store, Ground<W> ground) {
        this.clock = clock;
        this.errors = errors;
        this.store = store;
        this.ground = ground;
        if (store != null) {
            waiting.addAll(store.load());
        }
    }

    /**
     * Fills those of these cells, each as x, y and z in the world, that are empty and may be built in. What the tick's
     * limit leaves out follows in later ticks. Must run on the world's thread.
     *
     * @param refused told why, once, when nothing at all could be built because it is not allowed
     */
    public void place(
            W world, PlayerId player, List<int[]> cells, String blockId, Duration lasts, Consumer<Text> refused) {
        if (!ground.has(blockId)) {
            errors.accept("The game has no block " + blockId + " to build a construct of", null);
            return;
        }
        fill(new Order<>(world, player, blockId, clock.millis() + lasts.toMillis(), refused), cells, 0, false, null);
    }

    private void fill(Order<W> order, List<int[]> cells, int from, boolean built, Text why) {
        for (int i = from; i < cells.size() && !stopped; i++) {
            int[] at = cells.get(i);
            Result<Void> put = ground.put(order.world(), order.player(), at[0], at[1], at[2], order.blockId());
            if (put.isSuccess()) {
                placed.add(new Placed<>(order.world(), at[0], at[1], at[2], order.blockId(), order.until()));
                changed = true;
                built = true;
            } else if (put.error().code().equals(PowerBreaks.BUSY)) {
                int next = i;
                boolean any = built;
                Text said = why;
                ground.later(order.world(), () -> fill(order, cells, next, any, said));
                return;
            } else if (!NOT_A_REFUSAL.contains(put.error().code())) {
                why = put.error().message();
            }
        }
        if (!built && why != null) {
            order.refused().accept(why);
        }
    }

    /** Called every second: takes away the constructs whose time is up. */
    public void tick() {
        adopt();
        remove(clock.millis());
        if (changed && store != null) {
            save();
        }
    }

    /** Takes every construct away now, for when the server stops. */
    public void clear() {
        stopped = true;
        remove(Long.MAX_VALUE);
    }

    // Blocks left from the last run are taken up once their world is there.
    private void adopt() {
        waiting.removeIf(left -> {
            W world = ground.world(left.world());
            if (world == null) {
                // A world that has not come back a week after the block was due never will: an instance.
                boolean gone = clock.millis() - left.until() > GONE_AFTER_MILLIS;
                changed |= gone;
                return gone;
            }
            if (ground.has(left.name())) {
                placed.add(new Placed<>(world, left.x(), left.y(), left.z(), left.name(), left.until()));
            }
            return true;
        });
    }

    private void save() {
        changed = false;
        List<ConstructBlock> left = new ArrayList<>();
        for (Placed<W> block : placed) {
            left.add(new ConstructBlock(
                    ground.name(block.world()), block.x(), block.y(), block.z(), block.name(), block.until()));
        }
        left.addAll(waiting);
        store.save(left);
    }

    // A block leaves the list only once it is gone, so a save or a crash in between still has it.
    private void remove(long now) {
        Map<W, List<Placed<W>>> due = new HashMap<>();
        for (Placed<W> block : placed) {
            if (block.until() <= now && going.add(block)) {
                due.computeIfAbsent(block.world(), world -> new ArrayList<>()).add(block);
            }
        }
        due.forEach((world, blocks) -> {
            try {
                ground.run(world, () -> blocks.forEach(this::take));
            } catch (RuntimeException e) {
                // The world is closing and takes no more work: its blocks wait for the next start.
                blocks.forEach(going::remove);
            }
        });
    }

    private void take(Placed<W> block) {
        try {
            // A block whose chunk is away is tried again every second until the chunk is back.
            if (ground.swap(block.world(), block.x(), block.y(), block.z(), block.name(), null)
                    || ground.loaded(block.world(), block.x(), block.y(), block.z())) {
                placed.remove(block);
                stuck.remove(block);
                changed = true;
            }
        } catch (RuntimeException e) {
            // Tried again every second, said once.
            if (stuck.add(block)) {
                errors.accept("Could not take a construct away", e);
            }
        } finally {
            going.remove(block);
        }
    }

    /** The compass direction, as x and z steps, that a look mostly points in. */
    public static int[] facing(double lookX, double lookZ) {
        boolean alongX = Math.abs(lookX) >= Math.abs(lookZ);
        return new int[] {alongX ? (lookX >= 0 ? 1 : -1) : 0, alongX ? 0 : (lookZ >= 0 ? 1 : -1)};
    }

    /** The cells a scan of this size reads: a box two blocks ahead, level with the feet and centred. */
    public static java.util.List<net.ofatech.helixcore.domain.model.action.Blueprint.Cell> scanned(int size) {
        var cells = new java.util.ArrayList<net.ofatech.helixcore.domain.model.action.Blueprint.Cell>();
        int half = size / 2;
        for (int ahead = 2; ahead < 2 + size; ahead++) {
            for (int up = 0; up < size; up++) {
                for (int right = -half; right < size - half; right++) {
                    cells.add(new net.ofatech.helixcore.domain.model.action.Blueprint.Cell(ahead, up, right));
                }
            }
        }
        return cells;
    }

    /** How long a construct of a player's own shape stays: what was asked, up to the longest. */
    public static java.time.Duration stays(java.time.Duration asked) {
        java.time.Duration longest = net.ofatech.helixcore.domain.model.action.Action.Construct.LONGEST;
        return asked.compareTo(longest) > 0 ? longest : asked;
    }
}
