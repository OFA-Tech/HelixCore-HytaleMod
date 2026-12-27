package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.PlaceBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.UseBlockEvent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathSystems;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.world.Houses;
import net.ofatech.helixcore.domain.ports.Rooms;
import org.joml.Vector3d;
import org.joml.Vector3i;

/**
 * Reads houses from the blocks of the world, keeps townspeople in them, and hears beds being placed, used and
 * broken.
 */
public final class HytaleHomes {

    /** What the three systems tell the homes. */
    public interface Listener {

        /** A player placed or used a bed; answer with a line to tell them, or nothing to say nothing. */
        String settled(PlayerId player, String world, int x, int y, int z);

        /**
         * A player is breaking a bed; answer with why they may not, or empty. Whatever follows from the break
         * goes to {@code after}, and happens only if {@code cancelled} is still false there.
         */
        Optional<String> breaking(
                PlayerId player,
                String world,
                int x,
                int y,
                int z,
                java.util.function.BooleanSupplier cancelled,
                java.util.concurrent.Executor after);
    }

    private final BiConsumer<String, Throwable> errors;
    private final BiConsumer<PlayerId, String> tell;
    private final HytaleCreatureMemory memory;

    /**
     * @param errors receives what went wrong
     * @param tell says a line to a player
     */
    public HytaleHomes(
            HytaleCreatureMemory memory, BiConsumer<String, Throwable> errors, BiConsumer<PlayerId, String> tell) {
        this.memory = memory;
        this.errors = errors;
        this.tell = tell;
    }

    /** @return the houses of this server's worlds */
    public Rooms rooms() {
        return new Houses<>(new Land(), errors);
    }

    private final class Land implements Houses.Land<World> {

        @Override
        public World world(String name) {
            return Universe.get().getWorld(name);
        }

        @Override
        public int air() {
            return BlockType.EMPTY_ID;
        }

        @Override
        public int block(World world, int x, int y, int z) {
            return HytaleConstructs.block(world, x, y, z);
        }

        @Override
        public String id(int block) {
            BlockType type = BlockType.getAssetMap().getAsset(block);
            return type == null ? null : type.getId();
        }

        @Override
        public Optional<UUID> spawn(World world, String role, double x, double y, double z) {
            Store<EntityStore> store = world.getEntityStore().getStore();
            int index = NPCPlugin.get().getIndex(role);
            if (index < 0) {
                return Optional.empty();
            }
            var spawned = NPCPlugin.get()
                    .spawnEntity(
                            store,
                            index,
                            new Vector3d(x, y, z),
                            new Rotation3f(),
                            null,
                            (npc, holder, into) -> memory.townsperson(holder),
                            null);
            if (spawned == null) {
                return Optional.empty();
            }
            UUIDComponent id = store.getComponent(spawned.first(), UUIDComponent.getComponentType());
            return Optional.ofNullable(id).map(UUIDComponent::getUuid);
        }

        @Override
        public boolean exists(World world, UUID entity) {
            return ref(world, entity) != null;
        }

        @Override
        public Optional<double[]> at(World world, UUID entity) {
            Ref<EntityStore> ref = ref(world, entity);
            TransformComponent at =
                    ref == null ? null : ref.getStore().getComponent(ref, TransformComponent.getComponentType());
            return Optional.ofNullable(at)
                    .map(it -> new double[] {it.getPosition().x, it.getPosition().y, it.getPosition().z});
        }

        @Override
        public void move(World world, UUID entity, double x, double y, double z) {
            Ref<EntityStore> ref = ref(world, entity);
            Store<EntityStore> store = ref.getStore();
            TransformComponent at = store.getComponent(ref, TransformComponent.getComponentType());
            store.putComponent(ref, Teleport.getComponentType(), new Teleport(new Vector3d(x, y, z), at.getRotation()));
        }

        @Override
        public void later(World world, Runnable task) {
            world.execute(task);
        }

        @Override
        public void remove(World world, UUID entity) {
            Ref<EntityStore> ref = ref(world, entity);
            if (ref != null) {
                ref.getStore().removeEntity(ref, RemoveReason.REMOVE);
            }
        }

        private static Ref<EntityStore> ref(World world, UUID entity) {
            Ref<EntityStore> ref = world.getEntityStore().getRefFromUUID(entity);
            return ref != null && ref.isValid() ? ref : null;
        }
    }

    /** Hears every death; who was a townsperson is for the listener to know. */
    public DeathSystems.OnDeathSystem deaths(java.util.function.Consumer<UUID> died) {
        return new DeathSystems.OnDeathSystem() {
            @Nonnull
            @Override
            public Query<EntityStore> getQuery() {
                return Archetype.empty();
            }

            @Override
            public void onComponentAdded(
                    @Nonnull Ref<EntityStore> ref,
                    @Nonnull DeathComponent component,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands) {
                UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
                if (id == null) {
                    return;
                }
                try {
                    died.accept(id.getUuid());
                } catch (RuntimeException e) {
                    errors.accept("Could not record the death of a townsperson", e);
                }
            }
        };
    }

    /** Hears a home block being placed: the room is looked at once the block is there. */
    public EntityEventSystem<EntityStore, PlaceBlockEvent> placed(Predicate<String> beds, Listener listener) {
        return new EntityEventSystem<>(PlaceBlockEvent.class) {
            @Override
            public void handle(
                    int index,
                    @Nonnull ArchetypeChunk<EntityStore> chunk,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands,
                    @Nonnull PlaceBlockEvent event) {
                PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
                if (player == null
                        || event.isCancelled()
                        || event.getItemInHand() == null
                        || !beds.test(event.getItemInHand().getItemId())) {
                    return;
                }
                Vector3i at = new Vector3i(event.getTargetBlock());
                World world = store.getExternalData().getWorld();
                PlayerId id = PlayerId.of(player.getUuid());
                // After this tick: the block is not in the world until the event has been through every system.
                world.execute(() -> {
                    // A claim answers after this handler; a refused bed must not settle the house around it.
                    if (!event.isCancelled()) {
                        report(id, () -> listener.settled(id, world.getName(), at.x, at.y, at.z));
                    }
                });
            }

            @Nullable
            @Override
            public Query<EntityStore> getQuery() {
                return PlayerRef.getComponentType();
            }
        };
    }

    /** Hears a home block being used: the player is told what the room lacks, or that it is their home. */
    public EntityEventSystem<EntityStore, UseBlockEvent.Post> used(Predicate<String> beds, Listener listener) {
        return new EntityEventSystem<>(UseBlockEvent.Post.class) {
            @Override
            public void handle(
                    int index,
                    @Nonnull ArchetypeChunk<EntityStore> chunk,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands,
                    @Nonnull UseBlockEvent.Post event) {
                PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
                BlockType type = event.getBlockType();
                if (player == null || type == null || !beds.test(type.getId())) {
                    return;
                }
                Vector3i at = new Vector3i(event.getTargetBlock());
                World world = store.getExternalData().getWorld();
                PlayerId id = PlayerId.of(player.getUuid());
                // After this tick: what follows may add an entity or move the player.
                world.execute(() -> report(id, () -> listener.settled(id, world.getName(), at.x, at.y, at.z)));
            }

            @Nullable
            @Override
            public Query<EntityStore> getQuery() {
                return PlayerRef.getComponentType();
            }
        };
    }

    /** Hears the centre of a rite being used: the blocks around it are read and the rite, if drawn, is worked. */
    public EntityEventSystem<EntityStore, UseBlockEvent.Post> rites(
            Predicate<String> centres,
            java.util.function.BiFunction<
                            PlayerId,
                            String,
                            java.util.function.Function<net.ofatech.helixcore.domain.model.action.Rite.Blocks, String>>
                    worked) {
        return new EntityEventSystem<>(UseBlockEvent.Post.class) {
            @Override
            public void handle(
                    int index,
                    @Nonnull ArchetypeChunk<EntityStore> chunk,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands,
                    @Nonnull UseBlockEvent.Post event) {
                PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
                BlockType type = event.getBlockType();
                if (player == null || type == null || !centres.test(type.getId())) {
                    return;
                }
                Vector3i at = new Vector3i(event.getTargetBlock());
                World world = store.getExternalData().getWorld();
                PlayerId id = PlayerId.of(player.getUuid());
                world.execute(() -> report(
                        id,
                        () -> worked.apply(id, type.getId()).apply((x, y, z) -> {
                            int block = HytaleConstructs.block(world, at.x + x, at.y + y, at.z + z);
                            BlockType found = block == BlockType.EMPTY_ID
                                    ? null
                                    : BlockType.getAssetMap().getAsset(block);
                            return found == null || found.getId() == null ? "" : found.getId();
                        })));
            }

            @Nullable
            @Override
            public Query<EntityStore> getQuery() {
                return PlayerRef.getComponentType();
            }
        };
    }

    /** Hears a home block being broken: only its owner may, and then it is a home no longer. */
    public EntityEventSystem<EntityStore, BreakBlockEvent> broken(Predicate<String> beds, Listener listener) {
        return new EntityEventSystem<>(BreakBlockEvent.class) {
            @Override
            public void handle(
                    int index,
                    @Nonnull ArchetypeChunk<EntityStore> chunk,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands,
                    @Nonnull BreakBlockEvent event) {
                PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
                BlockType type = event.getBlockType();
                if (player == null || type == null || !beds.test(type.getId())) {
                    return;
                }
                Vector3i at = new Vector3i(event.getTargetBlock());
                PlayerId id = PlayerId.of(player.getUuid());
                try {
                    World world = store.getExternalData().getWorld();
                    // Cancelled or moved by a later handler, the bed stays and so does the home.
                    Optional<String> refused = listener.breaking(
                            id,
                            world.getName(),
                            at.x,
                            at.y,
                            at.z,
                            () -> event.isCancelled() || !event.getTargetBlock().equals(at),
                            world);
                    if (refused.isPresent()) {
                        event.setCancelled(true);
                        tell.accept(id, refused.get());
                    }
                } catch (RuntimeException e) {
                    errors.accept("Could not take a home down", e);
                }
            }

            @Nullable
            @Override
            public Query<EntityStore> getQuery() {
                return PlayerRef.getComponentType();
            }
        };
    }

    private void report(PlayerId player, Supplier<String> work) {
        try {
            String line = work.get();
            if (!line.isEmpty()) {
                tell.accept(player, line);
            }
        } catch (RuntimeException e) {
            errors.accept("Could not look at a room for " + player.value(), e);
        }
    }
}
