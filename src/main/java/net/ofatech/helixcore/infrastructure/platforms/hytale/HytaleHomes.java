package net.ofatech.helixcore.infrastructure.platforms.hytale;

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
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import net.ofatech.helixcore.domain.ports.Rooms;
import org.joml.Vector3d;
import org.joml.Vector3i;

/**
 * Reads rooms from the blocks of the world, keeps townspeople in them, and hears the home block being placed,
 * used and broken.
 */
public final class HytaleHomes implements Rooms {

    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** What the three systems tell the homes. */
    public interface Listener {

        /** A player placed or used a home block; answer with a line to tell them. */
        String settled(PlayerId player, String world, int x, int y, int z);

        /** A player is breaking a home block; answer with why they may not, or empty. */
        Optional<String> broken(PlayerId player, String world, int x, int y, int z);
    }

    private final BiConsumer<String, Throwable> errors;
    private final BiConsumer<PlayerId, String> tell;

    /**
     * @param errors receives what went wrong
     * @param tell says a line to a player
     */
    public HytaleHomes(BiConsumer<String, Throwable> errors, BiConsumer<PlayerId, String> tell) {
        this.errors = errors;
        this.tell = tell;
    }

    @Override
    public HomeRules.Room look(String worldName, int x, int y, int z, int largest) {
        World world = Universe.get().getWorld(worldName);
        Set<Long> cells = new HashSet<>();
        Map<String, Integer> blocks = new HashMap<>();
        if (world == null) {
            return new HomeRules.Room(cells, blocks, false, 0);
        }
        // The home block itself is where the air is followed from; every other block is a wall or furniture.
        Set<Long> counted = new HashSet<>();
        ArrayDeque<int[]> open = new ArrayDeque<>();
        open.add(new int[] {x, y, z});
        cells.add(Home.key(x, y, z));
        int radius = 0;
        while (!open.isEmpty()) {
            int[] at = open.poll();
            for (int[] side : SIDES) {
                int nx = at[0] + side[0];
                int ny = at[1] + side[1];
                int nz = at[2] + side[2];
                long key = Home.key(nx, ny, nz);
                if (cells.contains(key)) {
                    continue;
                }
                int block = HytaleConstructs.block(world, nx, ny, nz);
                if (block == BlockType.EMPTY_ID) {
                    if (cells.size() >= largest) {
                        return new HomeRules.Room(cells, blocks, false, radius);
                    }
                    cells.add(key);
                    open.add(new int[] {nx, ny, nz});
                    radius = Math.max(radius, Math.max(Math.abs(nx - x), Math.max(Math.abs(ny - y), Math.abs(nz - z))));
                } else if (counted.add(key)) {
                    BlockType type = BlockType.getAssetMap().getAsset(block);
                    if (type != null && type.getId() != null) {
                        blocks.merge(type.getId(), 1, Integer::sum);
                    }
                }
            }
        }
        return new HomeRules.Room(cells, blocks, true, radius);
    }

    @Override
    public Optional<UUID> settle(String worldName, int x, int y, int z, String role) {
        World world = Universe.get().getWorld(worldName);
        if (world == null) {
            return Optional.empty();
        }
        try {
            Store<EntityStore> store = world.getEntityStore().getStore();
            var spawned =
                    NPCPlugin.get().spawnNPC(store, role, null, new Vector3d(x + 0.5, y, z + 0.5), new Rotation3f());
            if (spawned == null) {
                return Optional.empty();
            }
            UUIDComponent id = store.getComponent(spawned.first(), UUIDComponent.getComponentType());
            return Optional.ofNullable(id).map(UUIDComponent::getUuid);
        } catch (RuntimeException e) {
            errors.accept("Could not move a " + role + " into a home", e);
            return Optional.empty();
        }
    }

    @Override
    public boolean keep(String worldName, int x, int y, int z, UUID entity, int farthest) {
        World world = Universe.get().getWorld(worldName);
        if (world == null) {
            return true;
        }
        try {
            Ref<EntityStore> ref = world.getEntityStore().getRefFromUUID(entity);
            if (ref == null || !ref.isValid()) {
                return false;
            }
            Store<EntityStore> store = ref.getStore();
            TransformComponent at = store.getComponent(ref, TransformComponent.getComponentType());
            if (at != null && at.getPosition().distance(new Vector3d(x + 0.5, y, z + 0.5)) > farthest) {
                store.putComponent(
                        ref,
                        Teleport.getComponentType(),
                        new Teleport(new Vector3d(x + 0.5, y, z + 0.5), at.getRotation()));
            }
            return true;
        } catch (RuntimeException e) {
            // Not knowing is not the same as gone: a second townsperson must never be spawned by mistake.
            errors.accept("Could not look for the townsperson of a home", e);
            return true;
        }
    }

    @Override
    public void dismiss(String worldName, UUID entity) {
        World world = Universe.get().getWorld(worldName);
        if (world == null) {
            return;
        }
        world.execute(() -> {
            try {
                Ref<EntityStore> ref = world.getEntityStore().getRefFromUUID(entity);
                if (ref != null && ref.isValid()) {
                    ref.getStore().removeEntity(ref, RemoveReason.REMOVE);
                }
            } catch (RuntimeException e) {
                errors.accept("Could not send a townsperson away", e);
            }
        });
    }

    /** Hears a home block being placed: the room is looked at once the block is there. */
    public EntityEventSystem<EntityStore, PlaceBlockEvent> placed(Supplier<String> marker, Listener listener) {
        return new EntityEventSystem<>(PlaceBlockEvent.class) {
            @Override
            public void handle(
                    int index,
                    @Nonnull ArchetypeChunk<EntityStore> chunk,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands,
                    @Nonnull PlaceBlockEvent event) {
                PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
                String wanted = marker.get();
                if (player == null
                        || wanted.isEmpty()
                        || event.isCancelled()
                        || event.getItemInHand() == null
                        || !wanted.equalsIgnoreCase(event.getItemInHand().getItemId())) {
                    return;
                }
                Vector3i at = new Vector3i(event.getTargetBlock());
                World world = store.getExternalData().getWorld();
                PlayerId id = PlayerId.of(player.getUuid());
                // After this tick: the block is not in the world until the event has been through every system.
                world.execute(() -> report(id, () -> listener.settled(id, world.getName(), at.x, at.y, at.z)));
            }

            @Nullable
            @Override
            public Query<EntityStore> getQuery() {
                return PlayerRef.getComponentType();
            }
        };
    }

    /** Hears a home block being used: the player is told what the room lacks, or that it is their home. */
    public EntityEventSystem<EntityStore, UseBlockEvent.Post> used(Supplier<String> marker, Listener listener) {
        return new EntityEventSystem<>(UseBlockEvent.Post.class) {
            @Override
            public void handle(
                    int index,
                    @Nonnull ArchetypeChunk<EntityStore> chunk,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands,
                    @Nonnull UseBlockEvent.Post event) {
                PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
                String wanted = marker.get();
                BlockType type = event.getBlockType();
                if (player == null || wanted.isEmpty() || type == null || !wanted.equalsIgnoreCase(type.getId())) {
                    return;
                }
                Vector3i at = event.getTargetBlock();
                World world = store.getExternalData().getWorld();
                PlayerId id = PlayerId.of(player.getUuid());
                report(id, () -> listener.settled(id, world.getName(), at.x, at.y, at.z));
            }

            @Nullable
            @Override
            public Query<EntityStore> getQuery() {
                return PlayerRef.getComponentType();
            }
        };
    }

    /** Hears a home block being broken: only its owner may, and then it is a home no longer. */
    public EntityEventSystem<EntityStore, BreakBlockEvent> broken(Supplier<String> marker, Listener listener) {
        return new EntityEventSystem<>(BreakBlockEvent.class) {
            @Override
            public void handle(
                    int index,
                    @Nonnull ArchetypeChunk<EntityStore> chunk,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands,
                    @Nonnull BreakBlockEvent event) {
                PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
                String wanted = marker.get();
                BlockType type = event.getBlockType();
                if (player == null || wanted.isEmpty() || type == null || !wanted.equalsIgnoreCase(type.getId())) {
                    return;
                }
                Vector3i at = event.getTargetBlock();
                PlayerId id = PlayerId.of(player.getUuid());
                try {
                    Optional<String> refused = listener.broken(
                            id, store.getExternalData().getWorld().getName(), at.x, at.y, at.z);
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
            tell.accept(player, work.get());
        } catch (RuntimeException e) {
            errors.accept("Could not look at a room for " + player.value(), e);
        }
    }
}
