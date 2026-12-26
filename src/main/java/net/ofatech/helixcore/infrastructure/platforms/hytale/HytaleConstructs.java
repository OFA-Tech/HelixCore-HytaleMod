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
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.BlockChangesApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockActor;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.action.Constructs;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Blueprint;
import net.ofatech.helixcore.domain.ports.ConstructStore;
import net.ofatech.helixcore.domain.ports.ConstructWorld;
import org.joml.Vector3d;

/**
 * Builds constructs: blocks conjured in a shape in front of a player, which vanish again. A construct only ever
 * fills empty space, and when its time is up only the blocks that are still its own are taken away, so it can
 * neither destroy nor leave anything behind that a player changed.
 */
public final class HytaleConstructs implements ConstructWorld {

    // The same way the game's own block command sets a block: no rotation, no filler, default settings.
    private static final int PLAIN = 0;

    /** Where a player stands and the compass direction they mostly face. */
    private record Stand(int x, int y, int z, int forwardX, int forwardZ) {}

    /** Gives the blocks of a shape, each as x, y and z from the player's feet, for the way they face. */
    @FunctionalInterface
    private interface Shape {
        List<int[]> cells(int forwardX, int forwardZ);
    }

    private final Constructs<World> ledger;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param clock tells when a construct's time is up
     * @param errors receives what went wrong
     * @param store where the blocks still standing are kept between runs; null keeps them in memory only
     */
    public HytaleConstructs(
            Clock clock, BiConsumer<String, Throwable> errors, ConstructStore store, BlockChangesApi changes) {
        this.errors = errors;
        this.ledger = new Constructs<>(clock, errors, store, new Constructs.Ground<World>() {
            @Override
            public World world(String name) {
                return com.hypixel.hytale.server.core.universe.Universe.get().getWorld(name);
            }

            @Override
            public String name(World world) {
                return world.getName();
            }

            @Override
            public boolean has(String blockId) {
                return index(blockId) > BlockType.EMPTY_ID;
            }

            @Override
            public boolean swap(World world, int x, int y, int z, String expected, String block) {
                int to = block == null ? BlockType.EMPTY_ID : index(block);
                return set(
                        world,
                        x,
                        y,
                        z,
                        expected == null ? BlockType.EMPTY_ID : index(expected),
                        to,
                        BlockType.getAssetMap().getAsset(to));
            }

            @Override
            public boolean loaded(World world, int x, int y, int z) {
                Ref<ChunkStore> section = world.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                return section != null && section.isValid();
            }

            @Override
            public Result<Void> put(World world, PlayerId player, int x, int y, int z, String blockId) {
                // Only empty space, whatever the game would let a block replace.
                if (block(world, x, y, z) != BlockType.EMPTY_ID) {
                    return Result.failure(Error.conflict(
                            "Blocks.NoRoom",
                            Text.key("controlcore.errors.blocks.no_room", "There is no room for the block.")));
                }
                return changes.place(
                        BlockActor.player("helixcore", player),
                        new BlockSpot(world.getName(), x, y, z),
                        blockId,
                        PLAIN);
            }

            @Override
            public void later(World world, Runnable task) {
                // world.execute alone could run it again in this same tick.
                CompletableFuture.delayedExecutor(50, TimeUnit.MILLISECONDS).execute(() -> {
                    try {
                        world.execute(task);
                    } catch (RuntimeException e) {
                        errors.accept("Could not finish a construct", e);
                    }
                });
            }

            @Override
            public void run(World world, Runnable task) {
                world.execute(task);
            }
        });
    }

    private static int index(String blockId) {
        return BlockType.getAssetMap().getIndex(blockId);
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
                Stand stand = stand(entity, store);
                if (stand != null) {
                    ledger.place(
                            world,
                            player,
                            shape.cells(stand.forwardX(), stand.forwardZ()).stream()
                                    .map(cell ->
                                            new int[] {stand.x() + cell[0], stand.y() + cell[1], stand.z() + cell[2]})
                                    .toList(),
                            blockId,
                            lasts,
                            why -> HytalePlayers.say(player, HytalePlayers.words(player, why)));
                }
            } catch (RuntimeException e) {
                errors.accept("Could not build a construct for " + playerRef.getUsername(), e);
            }
            return null;
        });
    }

    /** Called every second: takes away the constructs whose time is up. */
    public void tick() {
        ledger.tick();
    }

    /** Takes every construct away now, for when the server stops. */
    public void clear() {
        ledger.clear();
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
