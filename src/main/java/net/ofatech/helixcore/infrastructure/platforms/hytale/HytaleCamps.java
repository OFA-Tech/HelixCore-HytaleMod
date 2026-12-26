package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.component.system.tick.TickingSystem;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.event.events.ecs.PlaceBlockEvent;
import com.hypixel.hytale.server.core.prefab.PrefabStore;
import com.hypixel.hytale.server.core.prefab.selection.standard.BlockSelection;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Piece;
import org.joml.Vector3i;

/** How tribe camps hang on the game: a pass every world tick, players' placements and the design of a hut. */
public final class HytaleCamps {

    private static final String HUT = "Npc/Trork/Tent/Trork_Tent_001.prefab.json";

    private static List<Piece> hut;

    private HytaleCamps() {}

    /** Calls the pass once a tick on the world's thread, after the tick's systems, where blocks may change. */
    public static TickingSystem<EntityStore> pass(
            BiConsumer<String, Duration> pass, BiConsumer<String, Throwable> errors) {
        AtomicBoolean failed = new AtomicBoolean();
        return new TickingSystem<>() {
            @Override
            public void tick(float seconds, int index, @Nonnull Store<EntityStore> store) {
                World world = store.getExternalData().getWorld();
                Duration elapsed = Duration.ofNanos((long) (seconds * 1_000_000_000L));
                world.execute(() -> {
                    try {
                        pass.accept(world.getName(), elapsed);
                        failed.set(false);
                    } catch (RuntimeException | LinkageError e) {
                        if (!failed.getAndSet(true)) {
                            errors.accept("The tribe camps' tick failed", e);
                        }
                    }
                });
            }
        };
    }

    /** Hears every block a player places: where, and the block's id. */
    public static EntityEventSystem<EntityStore, PlaceBlockEvent> placed(
            BiConsumer<BlockSpot, String> listener, BiConsumer<String, Throwable> errors) {
        return new EntityEventSystem<>(PlaceBlockEvent.class) {
            @Override
            public void handle(
                    int index,
                    @Nonnull ArchetypeChunk<EntityStore> chunk,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands,
                    @Nonnull PlaceBlockEvent event) {
                String block = event.isCancelled() || event.getItemInHand() == null
                        ? null
                        : event.getItemInHand().getBlockKey();
                if (block == null) {
                    return;
                }
                Vector3i at = event.getTargetBlock();
                try {
                    listener.accept(
                            new BlockSpot(store.getExternalData().getWorld().getName(), at.x, at.y, at.z), block);
                } catch (RuntimeException | LinkageError e) {
                    errors.accept("A placed block could not be noted for the tribe camps", e);
                }
            }

            @Nullable
            @Override
            public Query<EntityStore> getQuery() {
                return PlayerRef.getComponentType();
            }
        };
    }

    /** The game's own Trork tent, as far as a camp builds it. Read once, at run time; never copied into our files. */
    public static synchronized List<Piece> hut() {
        if (hut == null) {
            BlockSelection prefab = PrefabStore.get().getAssetPrefab(HUT);
            List<Piece> pieces = new ArrayList<>();
            prefab.forEachBlock((x, y, z, block) -> {
                BlockType type = BlockType.getAssetMap().getAsset(block.blockId());
                // Filler cells belong to the block that placing their origin puts there.
                if (type != null && block.filler() == 0) {
                    // The anchor's own layer is the ground.
                    pieces.add(new Piece(
                            x - prefab.getAnchorX(),
                            y - prefab.getAnchorY() - 1,
                            z - prefab.getAnchorZ(),
                            type.getId(),
                            block.rotation()));
                }
            });
            List<Piece> built = Piece.hut(pieces);
            if (built.isEmpty()) {
                throw new IllegalStateException("No hut blocks in " + HUT);
            }
            hut = built;
        }
        return hut;
    }
}
