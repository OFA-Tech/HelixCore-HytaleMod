package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.TargetUtil;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Blueprint;
import net.ofatech.helixcore.domain.ports.ConstructWorld;
import net.ofatech.helixcore.infrastructure.persistence.SafeFile;
import org.joml.Vector3d;

/**
 * Builds constructs: blocks conjured in a shape in front of a player, which vanish again. A construct only ever
 * fills empty space, and when its time is up only the blocks that are still its own are taken away, so it can
 * neither destroy nor leave anything behind that a player changed.
 */
public final class HytaleConstructs implements ConstructWorld {

    // The same way the game's own block command sets a block: no rotation, no filler, default settings.
    private static final int PLAIN = 0;

    private record Placed(World world, int x, int y, int z, int block, String name, long until) {}

    /** A block read back from the file after a restart, until its world is there to take it from. */
    private record Waiting(String world, int x, int y, int z, String name, long until) {}

    /** Where a player stands and the compass direction they mostly face. */
    private record Stand(int x, int y, int z, int forwardX, int forwardZ) {}

    /** Gives the blocks of a shape, each as x, y and z from the player's feet, for the way they face. */
    @FunctionalInterface
    private interface Shape {
        List<int[]> cells(int forwardX, int forwardZ);
    }

    private final Queue<Placed> placed = new ConcurrentLinkedQueue<>();
    private final Queue<Waiting> waiting = new ConcurrentLinkedQueue<>();
    private static final long GONE_AFTER_MILLIS = 7L * 24 * 60 * 60 * 1000;
    // Where the blocks still standing are written, so a crash does not leave them in the world for ever.
    private final java.nio.file.Path file;
    private volatile boolean changed;
    private final Clock clock;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param clock tells when a construct's time is up
     * @param errors receives what went wrong
     */
    public HytaleConstructs(Clock clock, BiConsumer<String, Throwable> errors) {
        this(clock, errors, null);
    }

    /**
     * @param clock tells when a construct's time is up
     * @param errors receives what went wrong
     * @param file where the blocks still standing are kept between runs; null keeps them in memory only
     */
    public HytaleConstructs(Clock clock, BiConsumer<String, Throwable> errors, java.nio.file.Path file) {
        this.clock = clock;
        this.errors = errors;
        this.file = file;
        if (file != null && java.nio.file.Files.exists(file)) {
            try {
                for (String line : java.nio.file.Files.readAllLines(file)) {
                    String[] part = line.split("\t");
                    if (part.length == 6) {
                        try {
                            waiting.add(new Waiting(
                                    part[0],
                                    Integer.parseInt(part[1]),
                                    Integer.parseInt(part[2]),
                                    Integer.parseInt(part[3]),
                                    part[4],
                                    Long.parseLong(part[5])));
                        } catch (NumberFormatException e) {
                            SafeFile.keepBroken(file, e);
                            errors.accept("Skipped a construct that cannot be read in " + file + ": " + line, e);
                        }
                    }
                }
            } catch (java.io.IOException | RuntimeException e) {
                SafeFile.keepBroken(file, e);
                errors.accept("Could not read the constructs left standing in " + file, e);
            }
        }
    }

    // Blocks left from the last run are taken up once their world is there.
    private void adopt() {
        waiting.removeIf(left -> {
            World world = com.hypixel.hytale.server.core.universe.Universe.get().getWorld(left.world());
            if (world == null) {
                // A world that has not come back a week after the block was due never will: an instance.
                boolean gone = clock.millis() - left.until() > GONE_AFTER_MILLIS;
                changed |= gone;
                return gone;
            }
            int block = BlockType.getAssetMap().getIndex(left.name());
            if (block > BlockType.EMPTY_ID) {
                placed.add(new Placed(world, left.x(), left.y(), left.z(), block, left.name(), left.until()));
            }
            return true;
        });
    }

    private void save() {
        changed = false;
        List<String> lines = new ArrayList<>();
        for (Placed block : placed) {
            lines.add(String.join(
                    "\t",
                    block.world().getName(),
                    String.valueOf(block.x()),
                    String.valueOf(block.y()),
                    String.valueOf(block.z()),
                    block.name(),
                    String.valueOf(block.until())));
        }
        for (Waiting left : waiting) {
            lines.add(String.join(
                    "\t",
                    left.world(),
                    String.valueOf(left.x()),
                    String.valueOf(left.y()),
                    String.valueOf(left.z()),
                    left.name(),
                    String.valueOf(left.until())));
        }
        try {
            SafeFile.write(file, String.join("\n", lines));
        } catch (java.io.IOException | RuntimeException e) {
            errors.accept("Could not write the constructs left standing to " + file, e);
        }
    }

    /** Conjures one of the ready-made shapes where the player stands, facing the way they look. */
    public void build(PlayerId player, Action.Construct construct) {
        place(player, construct::cells, construct.blockId(), construct.lasts());
    }

    @Override
    public void build(PlayerId player, List<Blueprint.Cell> cells, String blockId, Duration lasts) {
        Duration stays = lasts.compareTo(Action.Construct.LONGEST) > 0 ? Action.Construct.LONGEST : lasts;
        place(
                player,
                (forwardX, forwardZ) -> cells.stream()
                        .map(cell -> cell.placed(forwardX, forwardZ))
                        .toList(),
                blockId,
                stays);
    }

    @Override
    public List<Blueprint.Cell> scan(PlayerId player, int size) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    Stand stand = stand(entity, store);
                    List<Blueprint.Cell> cells = new ArrayList<>();
                    if (stand == null) {
                        return cells;
                    }
                    int half = size / 2;
                    for (int ahead = 2; ahead < 2 + size; ahead++) {
                        for (int up = 0; up < size; up++) {
                            for (int right = -half; right < size - half; right++) {
                                Blueprint.Cell cell = new Blueprint.Cell(ahead, up, right);
                                int[] at = cell.placed(stand.forwardX(), stand.forwardZ());
                                if (block(world, stand.x() + at[0], stand.y() + at[1], stand.z() + at[2])
                                        != BlockType.EMPTY_ID) {
                                    cells.add(cell);
                                }
                            }
                        }
                    }
                    return cells;
                },
                List.of());
    }

    private void place(PlayerId player, Shape shape, String blockId, Duration lasts) {
        HytalePlayers.tell(player, (playerRef, entity, store, world) -> {
            try {
                int block = BlockType.getAssetMap().getIndex(blockId);
                BlockType type = block <= BlockType.EMPTY_ID
                        ? null
                        : BlockType.getAssetMap().getAsset(block);
                Stand stand = stand(entity, store);
                if (type == null) {
                    errors.accept("The game has no block " + blockId + " to build a construct of", null);
                }
                if (type == null || stand == null) {
                    return null;
                }
                long until = clock.millis() + lasts.toMillis();
                for (int[] cell : shape.cells(stand.forwardX(), stand.forwardZ())) {
                    int x = stand.x() + cell[0];
                    int y = stand.y() + cell[1];
                    int z = stand.z() + cell[2];
                    if (set(world, x, y, z, BlockType.EMPTY_ID, block, type)) {
                        placed.add(new Placed(world, x, y, z, block, blockId, until));
                        changed = true;
                    }
                }
            } catch (RuntimeException e) {
                errors.accept("Could not build a construct for " + playerRef.getUsername(), e);
            }
            return null;
        });
    }

    /** Called every second: takes away the constructs whose time is up. */
    public void tick() {
        adopt();
        remove(clock.millis());
        if (changed && file != null) {
            save();
        }
    }

    /** Takes every construct away now, for when the server stops. */
    public void clear() {
        remove(Long.MAX_VALUE);
    }

    private void remove(long now) {
        Map<World, List<Placed>> due = new HashMap<>();
        placed.removeIf(block -> {
            if (block.until() > now) {
                return false;
            }
            due.computeIfAbsent(block.world(), world -> new ArrayList<>()).add(block);
            return true;
        });
        due.forEach((world, blocks) -> {
            try {
                world.execute(() -> {
                    try {
                        BlockType empty = BlockType.getAssetMap().getAsset(BlockType.EMPTY_ID);
                        for (Placed block : blocks) {
                            if (!set(world, block.x(), block.y(), block.z(), block.block(), BlockType.EMPTY_ID, empty)
                                    && !loaded(world, block.x(), block.y(), block.z())) {
                                // Its chunk is away: it is tried again every second until the chunk is back.
                                placed.add(block);
                            }
                        }
                        // Only now are they gone: written before this, a crash would have lost the ones not yet taken.
                        changed = true;
                    } catch (RuntimeException e) {
                        errors.accept("Could not take a construct away", e);
                    }
                });
            } catch (RuntimeException e) {
                // The world is closing and takes no more work: its blocks wait for the next start.
                placed.addAll(blocks);
            }
        });
    }

    private static Stand stand(Ref<EntityStore> entity, Store<EntityStore> store) {
        TransformComponent transform = store.getComponent(entity, TransformComponent.getComponentType());
        if (transform == null) {
            return null;
        }
        Vector3d look = new Vector3d(TargetUtil.getLook(entity, store).getDirection());
        // A construct is laid out along the compass direction the player mostly faces.
        boolean alongX = Math.abs(look.x) >= Math.abs(look.z);
        return new Stand(
                (int) Math.floor(transform.getPosition().x),
                (int) Math.floor(transform.getPosition().y),
                (int) Math.floor(transform.getPosition().z),
                alongX ? (look.x >= 0 ? 1 : -1) : 0,
                alongX ? 0 : (look.z >= 0 ? 1 : -1));
    }

    static int block(World world, int x, int y, int z) {
        ChunkStore chunks = world.getChunkStore();
        Ref<ChunkStore> section = chunks.getChunkSectionReferenceAtBlock(x, y, z);
        BlockSection blocks = section == null || !section.isValid()
                ? null
                : chunks.getStore().getComponent(section, BlockSection.getComponentType());
        return blocks == null ? BlockType.EMPTY_ID : blocks.get(x, y, z);
    }

    private static boolean loaded(World world, int x, int y, int z) {
        Ref<ChunkStore> section = world.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
        return section != null && section.isValid();
    }

    // Sets a block only where the block there is the expected one. Must run on the world's thread.
    private static boolean set(World world, int x, int y, int z, int expected, int block, BlockType type) {
        ChunkStore chunks = world.getChunkStore();
        Ref<ChunkStore> section = chunks.getChunkSectionReferenceAtBlock(x, y, z);
        BlockSection blocks = section == null || !section.isValid()
                ? null
                : chunks.getStore().getComponent(section, BlockSection.getComponentType());
        return blocks != null
                && type != null
                && blocks.get(x, y, z) == expected
                && BlockOperations.setBlock(chunks, section, x, y, z, block, type, PLAIN, PLAIN, PLAIN);
    }
}
