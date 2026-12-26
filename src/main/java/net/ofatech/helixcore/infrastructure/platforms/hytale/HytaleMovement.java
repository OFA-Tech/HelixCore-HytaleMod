package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.ChangeVelocityType;
import com.hypixel.hytale.protocol.FlyMode;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.server.core.entity.entities.player.movement.MovementManager;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.modules.entity.EntityModule;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems;
import com.hypixel.hytale.server.core.modules.interaction.BlockHarvestUtils;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.TargetUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.api.BlockChangesApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockActor;
import net.ofatech.controlcore.domain.model.block.BlockChange;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.application.action.PowerBreaks;
import org.joml.Vector3d;
import org.joml.Vector3i;

/**
 * Ropes, powered flight and effects. Starting and stopping a move is a single change on the player's world
 * thread; what has to happen every tick (the rope's pull, blocks broken in flight, a hard landing) is done by one
 * system that only does work for players who have a rope or flight on.
 */
public final class HytaleMovement implements MovementApi {

    /** A hard landing needs at least this downward speed, in blocks per second. */
    private static final double HARD_LANDING = 14;

    /** Flying breaks blocks only above this speed, in blocks per second. */
    private static final double BREAKING_SPEED = 8;

    /** How strongly a stretched rope pulls back, per block of stretch. */
    private static final double ROPE_STIFFNESS = 6;

    private record Rope(Vector3d anchor, double length) {}

    /** How quickly something held by telekinesis closes on the point it is held at, per block of distance. */
    private static final double HOLD_STIFFNESS = 8;

    /** The fastest something held is moved, in blocks per second, however far it lags behind. */
    private static final double HOLD_SPEED = 30;

    /** Farther than this from where it should be, the hold breaks. */
    private static final double HOLD_BREAKS = 40;

    /** A flick of the aim on letting go throws at this many times the aim's speed, up to the cap. */
    private static final double FLICK_GAIN = 1.15;

    private static final double FLICK_CAP = 45;

    /** Let go faster than this, in blocks per second, what was held is hurt by the first thing it hits. */
    private static final double IMPACT_SPEED = 12;

    private static final long IMPACT_WINDOW_MILLIS = 3000;

    private static final class Held {
        final Ref<EntityStore> target;
        final double distance;
        // Where it was held last tick and how fast that point moves, smoothed: the speed of a flick.
        Vector3d lastPoint;
        final Vector3d aimSpeed = new Vector3d();

        Held(Ref<EntityStore> target, double distance) {
            this.target = target;
            this.distance = distance;
        }
    }

    private static final class Thrown {
        final Ref<EntityStore> target;
        final double speed;
        final long since = System.currentTimeMillis();
        Vector3d lastPosition;

        Thrown(Ref<EntityStore> target, double speed) {
            this.target = target;
            this.speed = speed;
        }
    }

    private static final class Flying {
        final Flight flight;
        double fallSpeed;
        Vector3i lastCell;
        List<Vector3i> toBreak = List.of();

        Flying(Flight flight) {
            this.flight = flight;
        }
    }

    private final Map<UUID, Rope> ropes = new ConcurrentHashMap<>();
    private final Map<UUID, Flying> flying = new ConcurrentHashMap<>();
    private final Map<UUID, Held> held = new ConcurrentHashMap<>();
    private final Map<UUID, Thrown> thrown = new ConcurrentHashMap<>();
    private volatile BiPredicate<UUID, UUID> spared = (holder, target) -> false;
    private final Predicate<PlayerId> mayBreakBlocks;
    private final BlockChangesApi changes;
    private final Consumer<PlayerId> movementRestored;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param mayBreakBlocks whether a player's flight may break blocks on this server
     * @param movementRestored called after flight ended and the player's movement went back to the game's
     *     defaults, so whatever else changes movement can apply itself again
     * @param errors receives what went wrong
     */
    public HytaleMovement(
            Predicate<PlayerId> mayBreakBlocks,
            BlockChangesApi changes,
            Consumer<PlayerId> movementRestored,
            BiConsumer<String, Throwable> errors) {
        this.mayBreakBlocks = mayBreakBlocks;
        this.changes = changes;
        this.movementRestored = movementRestored;
        this.errors = errors;
    }

    /** The system to register with the plugin's entity store. */
    public EntityTickingSystem<EntityStore> system() {
        return new Ticking();
    }

    /** Whether a player is in powered flight, and so takes no fall damage. */
    public boolean isFlying(UUID player) {
        return flying.containsKey(player);
    }

    /** Forgets a player who left. */
    public void forget(PlayerId player) {
        ropes.remove(player.value());
        flying.remove(player.value());
        held.remove(player.value());
        thrown.remove(player.value());
    }

    /**
     * Says which players telekinesis may not lift, such as members of the holder's own group.
     *
     * @param rule whether the second player is spared by the first
     */
    public void spare(BiPredicate<UUID, UUID> rule) {
        spared = rule;
    }

    @Override
    public boolean grab(PlayerId player, double range, double distance) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    Ref<EntityStore> target = TargetUtil.getTargetEntity(entity, (float) range, store);
                    PlayerRef other = target == null || !target.isValid()
                            ? null
                            : store.getComponent(target, PlayerRef.getComponentType());
                    if (target == null
                            || !target.isValid()
                            || target.equals(entity)
                            || (other != null && spared.test(player.value(), other.getUuid()))) {
                        held.remove(player.value());
                        return false;
                    }
                    // The newest grab wins: whoever else held it lets go.
                    held.values().removeIf(holding -> holding.target.equals(target));
                    held.put(player.value(), new Held(target, Math.max(1.5, distance)));
                    return true;
                },
                false);
    }

    @Override
    public void hurl(PlayerId player, double speed) {
        Held holding = held.remove(player.value());
        if (holding == null) {
            return;
        }
        HytalePlayers.tell(player, (playerRef, entity, store, world) -> {
            try {
                Velocity velocity = holding.target.isValid()
                        ? store.getComponent(holding.target, Velocity.getComponentType())
                        : null;
                if (velocity == null) {
                    return null;
                }
                Vector3d way = new Vector3d(TargetUtil.getLook(entity, store).getDirection()).mul(speed);
                // A quick sweep of the aim just before letting go throws harder than the plain throw.
                Vector3d flick = new Vector3d(holding.aimSpeed).mul(FLICK_GAIN);
                if (flick.length() > way.length()) {
                    way = flick.length() > FLICK_CAP ? flick.normalize(FLICK_CAP) : flick;
                }
                if (way.length() > 0.01) {
                    velocity.addInstruction(way, null, ChangeVelocityType.Set);
                }
                if (way.length() >= IMPACT_SPEED) {
                    thrown.put(player.value(), new Thrown(holding.target, way.length()));
                }
            } catch (RuntimeException e) {
                errors.accept("Could not throw what " + playerRef.getUsername() + " held", e);
            }
            return null;
        });
    }

    @Override
    public boolean pull(PlayerId player, double range, double speed) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    Vector3d toHook = toTargetBlock(entity, store, range);
                    Velocity velocity = store.getComponent(entity, Velocity.getComponentType());
                    if (toHook == null || velocity == null || toHook.length() < 0.5) {
                        return false;
                    }
                    velocity.addInstruction(toHook.normalize(speed), null, ChangeVelocityType.Set);
                    return true;
                },
                false);
    }

    @Override
    public boolean swing(PlayerId player, double range) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    Vector3d toHook = toTargetBlock(entity, store, range);
                    TransformComponent transform = store.getComponent(entity, TransformComponent.getComponentType());
                    if (toHook == null || transform == null) {
                        return false;
                    }
                    Vector3d anchor = new Vector3d(transform.getPosition()).add(toHook);
                    ropes.put(player.value(), new Rope(anchor, Math.max(2, toHook.length())));
                    return true;
                },
                false);
    }

    @Override
    public void release(PlayerId player) {
        ropes.remove(player.value());
    }

    @Override
    public void fly(PlayerId player, Optional<Flight> flight) {
        if (flight.isPresent()) {
            flying.put(player.value(), new Flying(flight.get()));
        } else if (flying.remove(player.value()) == null) {
            return;
        }
        HytalePlayers.tell(player, (playerRef, entity, store, world) -> {
            try {
                MovementManager movement =
                        store.getComponent(entity, EntityModule.get().getMovementManagerComponentType());
                if (movement == null) {
                    return null;
                }
                // Always from the game's defaults, so turning flight on twice cannot multiply the speed twice.
                movement.refreshDefaultSettings(entity, store);
                movement.applyDefaultSettings();
                if (flight.isPresent()) {
                    float speed = (float) flight.get().speed();
                    movement.getSettings().fly = FlyMode.Allowed;
                    movement.getSettings().horizontalFlySpeed *= speed;
                    movement.getSettings().verticalFlySpeed *= speed;
                }
                movement.update(playerRef.getPacketHandler());
                if (flight.isEmpty()) {
                    movementRestored.accept(player);
                }
            } catch (RuntimeException e) {
                errors.accept("Could not change the flight of " + playerRef.getUsername(), e);
            }
            return null;
        });
    }

    @Override
    public void particles(PlayerId player, String effect) {
        HytalePlayers.tell(player, (playerRef, entity, store, world) -> {
            try {
                TransformComponent transform = store.getComponent(entity, TransformComponent.getComponentType());
                if (transform != null) {
                    ParticleUtil.spawnParticleEffect(effect, transform.getPosition(), store);
                }
            } catch (RuntimeException e) {
                errors.accept("Could not show the effect " + effect, e);
            }
            return null;
        });
    }

    @Override
    public Optional<PlayerId> lookedAt(PlayerId player, double range) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    Ref<EntityStore> target = TargetUtil.getTargetEntity(entity, (float) range, store);
                    PlayerRef other = target == null || !target.isValid()
                            ? null
                            : store.getComponent(target, PlayerRef.getComponentType());
                    return other == null ? Optional.<PlayerId>empty() : Optional.of(PlayerId.of(other.getUuid()));
                },
                Optional.empty());
    }

    /** The way from the player to the middle of the block they look at, or {@code null} if none is in range. */
    private static Vector3d toTargetBlock(Ref<EntityStore> entity, Store<EntityStore> store, double range) {
        Vector3i block = TargetUtil.getTargetBlock(entity, range, store);
        TransformComponent transform = store.getComponent(entity, TransformComponent.getComponentType());
        if (block == null || transform == null) {
            return null;
        }
        return new Vector3d(block.x + 0.5, block.y + 0.5, block.z + 0.5).sub(transform.getPosition());
    }

    private final class Ticking extends EntityTickingSystem<EntityStore> {

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }

        @Override
        public void tick(
                float dt,
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            if (ropes.isEmpty() && flying.isEmpty() && held.isEmpty() && thrown.isEmpty()) {
                return;
            }
            PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
            if (player == null) {
                return;
            }
            Rope rope = ropes.get(player.getUuid());
            Flying flight = flying.get(player.getUuid());
            Thrown cast = thrown.get(player.getUuid());
            if (cast != null) {
                land(player, cast, chunk.getReferenceTo(index), dt, commands);
            }
            Held holding = held.get(player.getUuid());
            if (holding != null) {
                carry(player, holding, chunk.getReferenceTo(index), dt, commands);
            }
            if (rope == null && flight == null) {
                return;
            }
            Ref<EntityStore> entity = chunk.getReferenceTo(index);
            TransformComponent transform = chunk.getComponent(index, TransformComponent.getComponentType());
            Velocity velocity = chunk.getComponent(index, Velocity.getComponentType());
            if (entity == null || transform == null || velocity == null) {
                return;
            }
            try {
                if (rope != null) {
                    hold(rope, transform, velocity);
                }
                if (flight != null) {
                    fly(player, flight, entity, transform, velocity, chunk, index, store, commands);
                }
            } catch (RuntimeException e) {
                // A move that fails once would fail every tick: stop it instead of flooding the log.
                ropes.remove(player.getUuid());
                flying.remove(player.getUuid());
                errors.accept("Stopped the rope and flight of " + player.getUsername(), e);
            }
        }

        /** Moves what a player holds by telekinesis towards the point in front of their eyes. */
        private void carry(
                PlayerRef player,
                Held holding,
                Ref<EntityStore> holder,
                float dt,
                CommandBuffer<EntityStore> commands) {
            try {
                Ref<EntityStore> target = holding.target;
                TransformComponent there =
                        target.isValid() ? commands.getComponent(target, TransformComponent.getComponentType()) : null;
                Velocity velocity = there == null ? null : commands.getComponent(target, Velocity.getComponentType());
                if (velocity == null) {
                    // It died, left or was unloaded.
                    held.remove(player.getUuid());
                    return;
                }
                var look = TargetUtil.getLook(holder, commands);
                Vector3d point =
                        new Vector3d(look.getPosition()).add(new Vector3d(look.getDirection()).mul(holding.distance));
                if (holding.lastPoint != null && dt > 0) {
                    Vector3d moved = new Vector3d(point).sub(holding.lastPoint).div(dt);
                    holding.aimSpeed.mul(0.4).add(moved.mul(0.6));
                }
                holding.lastPoint = new Vector3d(point);
                Vector3d lag = point.sub(there.getPosition());
                if (lag.length() > HOLD_BREAKS) {
                    // Teleported away, or dragged through something it could not follow.
                    held.remove(player.getUuid());
                    return;
                }
                Vector3d pull = lag.mul(HOLD_STIFFNESS);
                if (pull.length() > HOLD_SPEED) {
                    pull.normalize(HOLD_SPEED);
                }
                velocity.addInstruction(pull, null, ChangeVelocityType.Set);
            } catch (RuntimeException e) {
                held.remove(player.getUuid());
                errors.accept("Stopped the telekinesis of " + player.getUsername(), e);
            }
        }

        /**
         * Watches what a player threw: the first time it is stopped short, by a wall or the ground, it is hurt
         * by how fast it was going.
         */
        private void land(
                PlayerRef player,
                Thrown flight,
                Ref<EntityStore> thrower,
                float dt,
                CommandBuffer<EntityStore> commands) {
            try {
                long flown = System.currentTimeMillis() - flight.since;
                TransformComponent there = flight.target.isValid()
                        ? commands.getComponent(flight.target, TransformComponent.getComponentType())
                        : null;
                if (there == null || flown > IMPACT_WINDOW_MILLIS) {
                    thrown.remove(player.getUuid());
                    return;
                }
                Vector3d now = new Vector3d(there.getPosition());
                Vector3d before = flight.lastPosition;
                flight.lastPosition = now;
                // The first moments are the throw taking hold, not a stop.
                if (before == null || dt <= 0 || flown < 250 || now.distance(before) / dt > flight.speed * 0.35) {
                    return;
                }
                thrown.remove(player.getUuid());
                int physical = DamageCause.getAssetMap().getIndex("Physical");
                if (physical >= 0) {
                    DamageSystems.executeDamage(
                            flight.target, commands, new Damage(new Damage.EntitySource(thrower), physical, (float)
                                    (4 + flight.speed * 0.45)));
                }
            } catch (RuntimeException e) {
                thrown.remove(player.getUuid());
                errors.accept("Stopped watching what " + player.getUsername() + " threw", e);
            }
        }

        /** A rope does nothing while slack; stretched, it removes the speed away from the anchor and pulls back. */
        private void hold(Rope rope, TransformComponent transform, Velocity velocity) {
            Vector3d fromAnchor = new Vector3d(transform.getPosition()).sub(rope.anchor());
            double distance = fromAnchor.length();
            if (distance <= rope.length() || distance == 0) {
                return;
            }
            Vector3d outward = fromAnchor.div(distance);
            Vector3d next = new Vector3d(velocity.getClientVelocity());
            double away = next.dot(outward);
            if (away > 0) {
                next.sub(new Vector3d(outward).mul(away));
            }
            next.sub(new Vector3d(outward).mul((distance - rope.length()) * ROPE_STIFFNESS));
            velocity.addInstruction(next, null, ChangeVelocityType.Set);
        }

        private void fly(
                PlayerRef player,
                Flying state,
                Ref<EntityStore> entity,
                TransformComponent transform,
                Velocity velocity,
                ArchetypeChunk<EntityStore> chunk,
                int index,
                Store<EntityStore> store,
                CommandBuffer<EntityStore> commands) {
            MovementStatesComponent component = chunk.getComponent(index, MovementStatesComponent.getComponentType());
            MovementStates states = component == null ? null : component.getMovementStates();
            if (states == null) {
                return;
            }
            Vector3d moving = velocity.getClientVelocity();
            Vector3d position = transform.getPosition();
            if (!states.onGround) {
                state.fallSpeed = Math.max(0, -moving.y);
                if (state.flight.breaksBlocks() && moving.length() >= BREAKING_SPEED) {
                    breakAhead(player, state, entity, position, moving, store, commands);
                }
                return;
            }
            double landed = state.fallSpeed;
            state.fallSpeed = 0;
            if (landed < HARD_LANDING || state.flight.landingRadius() <= 0) {
                return;
            }
            if (!state.flight.landingEffect().isEmpty()) {
                ParticleUtil.spawnParticleEffect(state.flight.landingEffect(), position, commands);
            }
            List<Ref<EntityStore>> hit = new ArrayList<>(
                    TargetUtil.getAllEntitiesInSphere(position, state.flight.landingRadius(), commands));
            // The cause is looked up by id: the constant for it is deprecated in the server.
            int physical = DamageCause.getAssetMap().getIndex("Physical");
            for (Ref<EntityStore> other : hit) {
                if (physical >= 0 && other != null && other.isValid() && !other.equals(entity)) {
                    DamageSystems.executeDamage(
                            other, commands, new Damage(new Damage.EntitySource(entity), physical, (float)
                                    state.flight.landingDamage()));
                }
            }
        }

        /** Breaks the 3x3x3 blocks around the point just ahead, once per block the player moves into. */
        private void breakAhead(
                PlayerRef player,
                Flying state,
                Ref<EntityStore> entity,
                Vector3d position,
                Vector3d moving,
                Store<EntityStore> store,
                CommandBuffer<EntityStore> commands) {
            Vector3d ahead = new Vector3d(moving).normalize(1.5).add(position).add(0, 1, 0);
            Vector3i cell =
                    new Vector3i((int) Math.floor(ahead.x), (int) Math.floor(ahead.y), (int) Math.floor(ahead.z));
            if (!mayBreakBlocks.test(PlayerId.of(player.getUuid()))) {
                return;
            }
            if (!cell.equals(state.lastCell)) {
                state.lastCell = cell;
                List<Vector3i> blocks = new ArrayList<>(27);
                for (int x = -1; x <= 1; x++) {
                    for (int y = -1; y <= 1; y++) {
                        for (int z = -1; z <= 1; z++) {
                            blocks.add(new Vector3i(cell.x + x, cell.y + y, cell.z + z));
                        }
                    }
                }
                state.toBreak = blocks;
            }
            if (state.toBreak.isEmpty()) {
                return;
            }
            World world = store.getExternalData().getWorld();
            BlockActor actor = BlockActor.player("helixcore", PlayerId.of(player.getUuid()));
            // ControlCore answers only outside tick systems.
            world.execute(() -> {
                if (!entity.isValid()) {
                    return;
                }
                state.toBreak = PowerBreaks.run(
                        state.toBreak,
                        at -> changes.ask(
                                actor, new BlockSpot(world.getName(), at.x, at.y, at.z), BlockChange.Kind.BREAK),
                        allowed -> BlockHarvestUtils.performBlockBreak(
                                entity,
                                null,
                                allowed,
                                0,
                                store,
                                world.getChunkStore().getStore()));
            });
        }
    }
}
