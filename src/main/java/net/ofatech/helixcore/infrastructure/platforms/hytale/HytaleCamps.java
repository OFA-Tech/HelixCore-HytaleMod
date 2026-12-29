package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.component.system.tick.TickingSystem;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.event.events.ecs.PlaceBlockEvent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.prefab.PrefabStore;
import com.hypixel.hytale.server.core.prefab.selection.standard.BlockSelection;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.spawning.spawnmarkers.SpawnMarkerEntity;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.application.tribe.CampWar;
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

    public static boolean hasWorld(String name) {
        return Universe.get().getWorld(name) != null;
    }

    public static boolean pvp(String world) {
        World here = Universe.get().getWorld(world);
        return here != null && here.getWorldConfig().isPvpEnabled();
    }

    /** Where each player in this world is; call on the world's thread. */
    public static List<CampWar.Near> players(String world) {
        World here = Universe.get().getWorld(world);
        if (here == null) {
            return List.of();
        }
        Store<EntityStore> store = here.getEntityStore().getStore();
        List<CampWar.Near> near = new ArrayList<>();
        for (PlayerRef player : here.getPlayerRefs()) {
            Ref<EntityStore> ref = player.getReference();
            if (ref == null || !ref.isValid() || ref.getStore() != store) {
                continue;
            }
            TransformComponent at = store.getComponent(ref, TransformComponent.getComponentType());
            if (at != null) {
                near.add(new CampWar.Near(
                        player.getUuid(),
                        at.getPosition().x(),
                        at.getPosition().y(),
                        at.getPosition().z(),
                        store.getComponent(ref, DeathComponent.getComponentType()) != null));
            }
        }
        return near;
    }

    /** A hit between two entities that did damage: their ids, and whether the one hurt is a player. */
    public interface Struck {
        void accept(UUID attacker, UUID hurt, boolean hurtPlayer);
    }

    /** Tells of every spawn marker that comes into a world, which is how the game's own villages are found. */
    public static RefSystem<EntityStore> markers(
            BiConsumer<String, BlockSpot> listener, BiConsumer<String, Throwable> errors) {
        return new RefSystem<>() {
            private final AtomicBoolean failed = new AtomicBoolean();

            @Override
            public Query<EntityStore> getQuery() {
                return Query.and(SpawnMarkerEntity.getComponentType(), TransformComponent.getComponentType());
            }

            @Override
            public void onEntityAdded(
                    @Nonnull Ref<EntityStore> ref,
                    @Nonnull AddReason reason,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands) {
                try {
                    var marker = store.getComponent(ref, SpawnMarkerEntity.getComponentType());
                    var at = store.getComponent(ref, TransformComponent.getComponentType());
                    if (marker == null || at == null) {
                        return;
                    }
                    listener.accept(
                            marker.getSpawnMarkerId(),
                            new BlockSpot(
                                    store.getExternalData().getWorld().getName(),
                                    (int) Math.floor(at.getPosition().x()),
                                    (int) Math.floor(at.getPosition().y()),
                                    (int) Math.floor(at.getPosition().z())));
                } catch (RuntimeException | LinkageError e) {
                    if (failed.compareAndSet(false, true)) {
                        errors.accept("A village of the game could not be recorded", e);
                    }
                }
            }

            @Override
            public void onEntityRemove(
                    @Nonnull Ref<EntityStore> ref,
                    @Nonnull RemoveReason reason,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands) {}
        };
    }

    public static DamageEventSystem struck(Struck listener, BiConsumer<String, Throwable> errors) {
        return new DamageEventSystem() {
            private final AtomicBoolean failed = new AtomicBoolean();

            @Nullable
            @Override
            public SystemGroup<EntityStore> getGroup() {
                DamageModule damage = DamageModule.get();
                return damage == null ? null : damage.getInspectDamageGroup();
            }

            @Override
            public Query<EntityStore> getQuery() {
                return UUIDComponent.getComponentType();
            }

            @Override
            public void handle(
                    int index,
                    @Nonnull ArchetypeChunk<EntityStore> chunk,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands,
                    @Nonnull Damage damage) {
                if (damage.isCancelled()
                        || damage.getAmount() <= 0
                        || !(damage.getSource() instanceof Damage.EntitySource source)) {
                    return;
                }
                Ref<EntityStore> attacker = source.getRef();
                UUIDComponent by = attacker == null || !attacker.isValid()
                        ? null
                        : store.getComponent(attacker, UUIDComponent.getComponentType());
                UUIDComponent hurt = chunk.getComponent(index, UUIDComponent.getComponentType());
                if (by == null || hurt == null) {
                    return;
                }
                try {
                    listener.accept(
                            by.getUuid(),
                            hurt.getUuid(),
                            chunk.getComponent(index, PlayerRef.getComponentType()) != null);
                } catch (RuntimeException | LinkageError e) {
                    if (!failed.getAndSet(true)) {
                        errors.accept("The tribe camps could not follow a hit", e);
                    }
                }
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
            hut = prefab(HUT).orElseThrow(() -> new IllegalStateException("No hut blocks in " + HUT));
        }
        return hut;
    }

    public static boolean hasRole(String role) {
        return NPCPlugin.get().getIndex(role) >= 0;
    }

    /** A hut's blocks from any asset pack, empty when there is no such prefab or nothing in it can be built. */
    public static Optional<List<Piece>> prefab(String name) {
        List<Piece> built;
        try {
            BlockSelection prefab = PrefabStore.get().getAssetPrefabFromAnyPack(name);
            if (prefab == null) {
                return Optional.empty();
            }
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
            built = Piece.hut(pieces);
        } catch (RuntimeException e) {
            // A missing or broken file: the caller falls back and says which pack asked for it.
            return Optional.empty();
        }
        return built.isEmpty() ? Optional.empty() : Optional.of(built);
    }
}
