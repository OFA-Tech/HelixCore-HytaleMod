package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.BlockMaterial;
import com.hypixel.hytale.protocol.ChangeVelocityType;
import com.hypixel.hytale.protocol.FlyMode;
import com.hypixel.hytale.protocol.GameMode;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.server.core.asset.type.blockhitbox.BlockBoundingBoxes;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.movement.MovementManager;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.modules.entity.EntityModule;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.modules.physics.systems.IVelocityModifyingSystem;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.system.PlayerVelocityInstructionSystem;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.ToDoubleBiFunction;
import javax.annotation.Nonnull;
import org.joml.Vector3d;

/**
 * Wall climbing on full solid blocks, for players with the wall-climb trait: walking into a wall goes up, crouching
 * goes down, doing neither sticks. Adapted from AbilityAPI's WallClimbSystem (CC0).
 *
 * <p>Forced flight is what cancels gravity while sticking, but in it the client ignores a vertical velocity, so it
 * is only on while the player neither climbs nor descends.
 */
public final class HytaleWallClimb extends EntityTickingSystem<EntityStore> implements IVelocityModifyingSystem {

    private static final double[] PROBES = {0.4, 0.75, 1.1};
    // Extra look angles, so the player need not face the wall exactly.
    private static final double[] YAW_OFFSETS = {0.0, 0.28, -0.28};
    private static final float UP = 7.0f;
    private static final float UP_JUMPING = 9.0f;
    private static final float DOWN = -4.0f;
    private static final float INTO_WALL = 0.6f;

    private final ToDoubleBiFunction<UUID, String> traits;
    private final Predicate<UUID> mayFly;
    // Players this system put in forced flight, the only ones whose flight it puts back.
    private final Set<UUID> stuck = ConcurrentHashMap.newKeySet();

    /**
     * @param traits a player's value of a trait
     * @param mayFly whether a player may fly for another reason, so leaving a wall keeps their flight
     */
    public HytaleWallClimb(ToDoubleBiFunction<UUID, String> traits, Predicate<UUID> mayFly) {
        this.traits = traits;
        this.mayFly = mayFly;
    }

    @Nonnull
    @Override
    public Query<EntityStore> getQuery() {
        return PlayerRef.getComponentType();
    }

    @Nonnull
    @Override
    public Set<Dependency<EntityStore>> getDependencies() {
        return Set.of(new SystemDependency<>(Order.BEFORE, PlayerVelocityInstructionSystem.class));
    }

    @Override
    public void tick(
            float dt,
            int index,
            @Nonnull ArchetypeChunk<EntityStore> chunk,
            @Nonnull Store<EntityStore> store,
            @Nonnull CommandBuffer<EntityStore> commands) {
        PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
        Ref<EntityStore> entity = chunk.getReferenceTo(index);
        if (player == null || entity == null || !entity.isValid()) {
            return;
        }
        UUID uuid = player.getUuid();
        boolean climber = traits.applyAsDouble(uuid, HytaleTraitSystems.WALL_CLIMB) > 0;
        // Everyone else is left alone: nothing below may touch the movement of a player without the trait.
        if (!climber && !stuck.contains(uuid)) {
            return;
        }
        TransformComponent transform = store.getComponent(entity, TransformComponent.getComponentType());
        MovementStatesComponent statesComponent =
                store.getComponent(entity, MovementStatesComponent.getComponentType());
        MovementStates states = statesComponent == null ? null : statesComponent.getMovementStates();
        Vector3d wall = climber && transform != null && states != null
                ? wallDirection(store.getExternalData().getWorld().getChunkStore(), store, entity, transform)
                : null;
        boolean pressing = wall != null
                && (states.walking || states.running || states.sprinting || states.jumping || !states.horizontalIdle);
        boolean onWall = wall != null
                && (pressing
                        || !states.onGround
                        || states.climbing
                        || states.falling
                        || states.mantling
                        || states.flying);
        boolean up = onWall && pressing && !states.crouching;
        boolean down = onWall && states.crouching;

        MovementManager movement = store.getComponent(entity, EntityModule.get().getMovementManagerComponentType());
        if (movement != null && movement.getSettings() != null) {
            stick(movement, onWall && !up && !down, player, chunk.getComponent(index, Player.getComponentType()));
        }
        Velocity velocity = up || down ? store.getComponent(entity, Velocity.getComponentType()) : null;
        if (velocity == null) {
            return;
        }
        Vector3d current = velocity.getClientVelocity();
        float vertical = states.jumping ? UP_JUMPING : down ? DOWN : UP;
        velocity.addInstruction(
                new Vector3d(
                        current.x + (up ? wall.x * INTO_WALL : 0), vertical, current.z + (up ? wall.z * INTO_WALL : 0)),
                null,
                ChangeVelocityType.Set);
    }

    private void stick(MovementManager movement, boolean stick, PlayerRef player, Player component) {
        UUID uuid = player.getUuid();
        FlyMode wanted;
        if (stick) {
            stuck.add(uuid);
            wanted = FlyMode.Forced;
        } else if (stuck.remove(uuid)) {
            boolean creative = component != null && component.getGameMode() == GameMode.Creative;
            FlyMode normal =
                    movement.getDefaultSettings() == null ? FlyMode.Disabled : movement.getDefaultSettings().fly;
            wanted = creative || mayFly.test(uuid)
                    ? FlyMode.Allowed
                    : normal == FlyMode.Forced ? FlyMode.Disabled : normal;
        } else {
            return;
        }
        if (movement.getSettings().fly != wanted) {
            movement.getSettings().fly = wanted;
            movement.update(player.getPacketHandler());
        }
    }

    private static Vector3d wallDirection(
            ChunkStore chunks, Store<EntityStore> store, Ref<EntityStore> entity, TransformComponent transform) {
        Vector3d position = transform.getPosition();
        HeadRotation head = store.getComponent(entity, HeadRotation.getComponentType());
        float yaw = head != null
                ? head.getRotation().yaw()
                : transform.getRotation().yaw();
        int ownX = (int) Math.floor(position.x);
        int ownZ = (int) Math.floor(position.z);
        int feet = (int) Math.floor(position.y);
        int headY = (int) Math.floor(position.y + 1.6);
        for (double offset : YAW_OFFSETS) {
            double dirX = -Math.sin(yaw + offset);
            double dirZ = -Math.cos(yaw + offset);
            for (double distance : PROBES) {
                int x = (int) Math.floor(position.x + dirX * distance);
                int z = (int) Math.floor(position.z + dirZ * distance);
                for (int y = feet; y <= headY; y++) {
                    // The floor is not a wall: skip a height where the player's own cell is solid.
                    if (!solid(chunks, ownX, y, ownZ) && solid(chunks, x, y, z)) {
                        return new Vector3d(dirX, 0, dirZ);
                    }
                }
            }
        }
        return null;
    }

    // Full cubes only; plants and other part-blocks have their own hitboxes.
    private static boolean solid(ChunkStore chunks, int x, int y, int z) {
        Ref<ChunkStore> section = chunks.getChunkSectionReferenceAtBlock(x, y, z);
        BlockSection blocks = section == null || !section.isValid()
                ? null
                : chunks.getStore().getComponent(section, BlockSection.getComponentType());
        int block = blocks == null ? BlockType.EMPTY_ID : blocks.get(x, y, z);
        BlockType type =
                block == BlockType.EMPTY_ID ? null : BlockType.getAssetMap().getAsset(block);
        return type != null
                && type.getMaterial() == BlockMaterial.Solid
                && type.getHitboxTypeIndex() == BlockBoundingBoxes.DEFAULT_ID;
    }
}
