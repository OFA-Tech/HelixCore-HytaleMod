package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.protocol.ChangeVelocityType;
import com.hypixel.hytale.protocol.SoundCategory;
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect;
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.OverlapBehavior;
import com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent;
import com.hypixel.hytale.server.core.entity.AnimationUtils;
import com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatValue;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.modules.projectile.ProjectileModule;
import com.hypixel.hytale.server.core.modules.projectile.config.ProjectileConfig;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.SoundUtil;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.TargetUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.action.Links;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Action.Target;
import net.ofatech.helixcore.domain.model.action.Marks;
import net.ofatech.helixcore.domain.ports.ActionWorld;
import org.joml.Vector3d;

/**
 * Carries out actions in the game. Actions wait in a line per player and are done by one system on the player's
 * next tick, where the game allows spawning projectiles and hurting entities.
 */
public final class HytaleActions implements ActionWorld {

    private final Map<UUID, Queue<Waiting>> waiting = new ConcurrentHashMap<>();
    private volatile java.util.function.Predicate<UUID> frozen = player -> false;
    private final BiConsumer<String, Throwable> errors;
    // The marks holders placed on targets; every use is inside synchronized (marks).
    private final Marks<Ref<EntityStore>> marks = new Marks<>();
    private volatile BiConsumer<UUID, Action.Bonus> statuses = (holder, status) -> {};
    private volatile java.util.function.Consumer<UUID> dispels = holder -> {};
    private volatile Regards regards = (creature, player, change) -> {};

    /** Changes what a creature thinks of a player. */
    @FunctionalInterface
    public interface Regards {
        void change(UUID creature, UUID player, Action.Regard change);
    }

    public void regards(Regards regards) {
        this.regards = regards;
    }

    private volatile BiConsumer<UUID, UUID> healed = (healer, player) -> {};

    /** @param healed hears a player whose action gave another player health, and that player */
    public void healed(BiConsumer<UUID, UUID> healed) {
        this.healed = healed;
    }

    private volatile Rites rites = (player, blockId, blocks) -> {};

    /** Works a rite at a block a player looked at. */
    @FunctionalInterface
    public interface Rites {
        void work(UUID player, String blockId, net.ofatech.helixcore.domain.model.action.Rite.Blocks blocks);
    }

    /** @param rites works the rite whose centre is the block of that id, reading the blocks around it */
    public void rites(Rites rites) {
        this.rites = rites;
    }

    private volatile java.util.function.Predicate<UUID> warded = holder -> false;
    private volatile BiConsumer<UUID, String> curses = (holder, affliction) -> {};
    private volatile BiConsumer<UUID, net.ofatech.helixcore.domain.model.action.Reaction> reacted =
            (player, reaction) -> {};
    private final Map<String, net.ofatech.helixcore.domain.model.action.Reaction> reactions =
            new java.util.concurrent.ConcurrentHashMap<>();

    // Who each holder is tied to, and until when.
    private final Links<Ref<EntityStore>> links = new Links<>(holder -> this.warded.test(holder));

    /**
     * @param warded whether a holder refuses links and curses
     * @param curses gives a player an affliction someone else put on them
     * @param reacted hears the player whose mark completed a reaction
     */
    public void reaching(
            java.util.function.Predicate<UUID> warded,
            BiConsumer<UUID, String> curses,
            BiConsumer<UUID, net.ofatech.helixcore.domain.model.action.Reaction> reacted) {
        this.warded = warded;
        this.curses = curses;
        this.reacted = reacted;
    }

    /** Registers what happens when marks meet on one target. */
    public void reaction(net.ofatech.helixcore.domain.model.action.Reaction reaction) {
        reactions.put(reaction.id(), reaction);
    }

    private volatile Copies copies = (player, from, time) -> {};

    /** Hears a player copying the last ability of another holder. */
    @FunctionalInterface
    public interface Copies {
        void copy(UUID player, UUID from, java.time.Duration time);
    }

    /**
     * @param dispels ends the statuses a holder carries
     * @param copies gives a player the last ability of another holder for a while
     */
    public void counters(java.util.function.Consumer<UUID> dispels, Copies copies) {
        this.dispels = dispels;
        this.copies = copies;
    }

    private final HytaleActors actors;
    private volatile java.util.function.Function<UUID, java.util.Set<UUID>> companions = id -> java.util.Set.of();

    /**
     * @param errors receives an action the game refused, for example one naming an effect that does not exist
     */
    public HytaleActions(BiConsumer<String, Throwable> errors) {
        this(errors, null);
    }

    /**
     * @param errors receives an action the game refused
     * @param actors who holds powers besides players, so NPCs can run actions too; {@code null} for players only
     */
    public HytaleActions(BiConsumer<String, Throwable> errors, HytaleActors actors) {
        this.errors = errors;
        this.actors = actors;
    }

    @Override
    public void run(PlayerId player, Action action) {
        instance(player, action, started -> {});
    }

    @Override
    public void instance(PlayerId player, Action action, Consumer<Boolean> done) {
        waiting.computeIfAbsent(player.value(), id -> new ConcurrentLinkedQueue<>())
                .add(new Waiting(action, done));
    }

    // {@code done} is only listened to for the instance actions.
    private record Waiting(Action action, Consumer<Boolean> done) {}

    /** @param frozen the players no push moves */
    public void frozen(java.util.function.Predicate<UUID> frozen) {
        this.frozen = frozen;
    }

    /**
     * @param companions the other online members of a holder's group, for actions that reach the group
     */
    public void companions(java.util.function.Function<UUID, java.util.Set<UUID>> companions) {
        this.companions = companions;
    }

    /** Drops the actions still waiting for a player who left, and the marks they placed. */
    public void forget(PlayerId player) {
        Queue<Waiting> dropped = waiting.remove(player.value());
        if (dropped != null) {
            dropped.forEach(one -> one.done().accept(false));
        }
        links.forget(player.value());
        synchronized (marks) {
            marks.forget(player.value().toString());
        }
    }

    /**
     * @param statuses gives a holder, by id, the timed trait bonus a move put on them
     */
    public void statuses(BiConsumer<UUID, Action.Bonus> statuses) {
        this.statuses = statuses;
    }

    /**
     * @return the system that does the waiting actions; register it once
     */
    public EntityTickingSystem<EntityStore> system() {
        return new Ticking();
    }

    private final class Ticking extends EntityTickingSystem<EntityStore> {

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            // Everything alive: players, and the NPCs that hold powers.
            return actors == null ? PlayerRef.getComponentType() : Query.and(EntityStatMap.getComponentType());
        }

        @Override
        public void tick(
                float dt,
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            if (waiting.isEmpty()) {
                return;
            }
            Ref<EntityStore> entity = chunk.getReferenceTo(index);
            PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
            UUID id = player != null ? player.getUuid() : actors == null ? null : actors.idOf(entity, store);
            Queue<Waiting> queue = id == null ? null : waiting.get(id);
            if (queue == null || entity == null || !entity.isValid()) {
                return;
            }
            for (Waiting one = queue.poll(); one != null; one = queue.poll()) {
                try {
                    act(one.action(), entity, commands, one.done());
                } catch (RuntimeException e) {
                    errors.accept("Could not run " + one.action() + " for " + id, e);
                    one.done().accept(false);
                }
            }
        }
    }

    private void act(
            Action action, Ref<EntityStore> self, CommandBuffer<EntityStore> commands, Consumer<Boolean> done) {
        switch (action) {
            case Action.Damage damage -> {
                // Looked up by id: the constant for it is deprecated in the server.
                int physical = DamageCause.getAssetMap().getIndex("Physical");
                for (Ref<EntityStore> target : targets(damage.target(), damage.range(), self, commands)) {
                    DamageSystems.executeDamage(
                            target, commands, new Damage(new Damage.EntitySource(self), physical, (float)
                                    damage.amount()));
                }
            }
            case Action.Heal heal -> {
                for (Ref<EntityStore> target : targets(heal.target(), heal.range(), self, commands)) {
                    EntityStatMap stats = commands.getComponent(target, EntityStatMap.getComponentType());
                    if (stats == null) {
                        continue;
                    }
                    EntityStatValue health = stats.get(DefaultEntityStatTypes.getHealth());
                    float before = health == null ? 0 : health.get();
                    float after = stats.addStatValue(DefaultEntityStatTypes.getHealth(), (float) heal.amount());
                    UUID healer = playerId(self, commands);
                    UUID player = playerId(target, commands);
                    if (net.ofatech.helixcore.application.action.ActionService.healedAnother(
                            before, after, healer, player)) {
                        healed.accept(healer, player);
                    }
                }
            }
            case Action.Regard regard -> {
                UUID player = playerId(self, commands);
                if (player == null || actors == null) {
                    return;
                }
                for (Ref<EntityStore> target : targets(regard.target(), regard.range(), self, commands)) {
                    UUID creature = actors.idOf(target, commands);
                    if (creature != null) {
                        regards.change(creature, player, regard);
                    }
                }
            }
            case Action.Effect effect -> {
                EntityEffect asset = EntityEffect.getAssetMap().getAsset(effect.effectId());
                if (asset == null) {
                    throw new IllegalArgumentException("The game has no entity effect " + effect.effectId());
                }
                for (Ref<EntityStore> target : targets(effect.target(), effect.range(), self, commands)) {
                    EffectControllerComponent effects =
                            commands.getComponent(target, EffectControllerComponent.getComponentType());
                    if (effects != null) {
                        effects.addEffect(
                                target,
                                asset,
                                effect.time().toMillis() / 1000f,
                                OverlapBehavior.OVERWRITE,
                                commands,
                                self);
                    }
                }
            }
            case Action.Launch launch -> {
                Velocity velocity = commands.getComponent(self, Velocity.getComponentType());
                if (velocity != null) {
                    Vector3d look =
                            new Vector3d(TargetUtil.getLook(self, commands).getDirection());
                    double[] speed = net.ofatech.helixcore.application.action.ActionService.launch(
                            look.x, look.y, look.z, launch.forward(), launch.up());
                    Vector3d thrown = new Vector3d(speed[0], speed[1], speed[2]);
                    velocity.addInstruction(thrown, null, ChangeVelocityType.Set);
                }
            }
            case Action.Push push -> {
                Vector3d from = position(self, commands);
                for (Ref<EntityStore> target : targets(push.target(), push.range(), self, commands)) {
                    Velocity velocity = commands.getComponent(target, Velocity.getComponentType());
                    Vector3d away = new Vector3d(position(target, commands)).sub(from);
                    UUID pushed = playerId(target, commands);
                    if (velocity != null
                            && net.ofatech.helixcore.application.action.MovementRules.movable(pushed, frozen)
                            && net.ofatech.helixcore.application.action.ActionService.pushes(away.length())) {
                        velocity.addInstruction(away.normalize(push.speed()), null, ChangeVelocityType.Add);
                    }
                }
            }
            case Action.Projectile projectile -> {
                ProjectileConfig config = ProjectileConfig.getAssetMap().getAsset(projectile.projectileId());
                if (config == null) {
                    throw new IllegalArgumentException("The game has no projectile " + projectile.projectileId());
                }
                Transform look = TargetUtil.getLook(self, commands);
                ProjectileModule.get().spawnProjectile(self, commands, config, look.getPosition(), look.getDirection());
            }
            case Action.Status status -> {
                Action.Bonus bonus = new Action.Bonus(status.traitId(), status.value(), status.time());
                for (Ref<EntityStore> target : targets(status.target(), status.range(), self, commands)) {
                    UUID holder = actors == null ? playerId(target, commands) : actors.idOf(target, commands);
                    if (holder != null) {
                        statuses.accept(holder, bonus);
                    }
                }
            }
            case Action.Dispel dispel -> {
                List<Ref<EntityStore>> reached = dispel.target() == Target.SELF
                        ? List.of(self)
                        : targets(dispel.target(), dispel.range(), self, commands);
                for (Ref<EntityStore> target : reached) {
                    UUID holder = actors == null ? playerId(target, commands) : actors.idOf(target, commands);
                    if (holder != null) {
                        dispels.accept(holder);
                    }
                    synchronized (marks) {
                        marks.clear(target);
                    }
                    EffectControllerComponent effects =
                            commands.getComponent(target, EffectControllerComponent.getComponentType());
                    if (effects != null) {
                        effects.clearEffects(target, commands);
                    }
                }
            }
            case Action.Copy copy -> {
                UUID copier = playerId(self, commands);
                for (Ref<EntityStore> target : targets(Target.LOOKED_AT, copy.range(), self, commands)) {
                    UUID holder = actors == null ? playerId(target, commands) : actors.idOf(target, commands);
                    if (copier != null && holder != null) {
                        copies.copy(copier, holder, copy.time());
                    }
                }
            }
            case Action.Mark mark -> {
                String owner = owner(self, commands);
                long now = System.currentTimeMillis();
                List<Ref<EntityStore>> reached = targets(mark.target(), mark.range(), self, commands);
                // What a reaction does runs after the lock: it is shared by every world.
                List<Runnable> met = new ArrayList<>();
                synchronized (marks) {
                    marks.purge(now, gone -> !gone.isValid());
                    for (Ref<EntityStore> target : reached) {
                        marks.add(
                                owner,
                                mark.markId(),
                                target,
                                mark.stacks(),
                                mark.max(),
                                now,
                                mark.lasts().toMillis());
                        marks.react(
                                        net.ofatech.helixcore.application.action.ActionService.inOrder(reactions),
                                        target,
                                        now)
                                .ifPresent(reaction -> met.add(() -> happen(reaction, target, self, commands)));
                    }
                }
                Later.all(met);
            }
            case Action.WorkRite work -> {
                UUID worker = playerId(self, commands);
                org.joml.Vector3i at = TargetUtil.getTargetBlock(self, work.range(), commands);
                if (worker != null && at != null) {
                    var world = self.getStore().getExternalData().getWorld();
                    // After this tick: what the rite does may add an entity or move the player.
                    world.execute(() -> {
                        try {
                            int centre = HytaleConstructs.block(world, at.x, at.y, at.z);
                            var type = centre
                                            == com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType
                                                    .EMPTY_ID
                                    ? null
                                    : com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType.getAssetMap()
                                            .getAsset(centre);
                            if (type == null || type.getId() == null) {
                                return;
                            }
                            rites.work(worker, type.getId(), (x, y, z) -> {
                                int block = HytaleConstructs.block(world, at.x + x, at.y + y, at.z + z);
                                var found = block
                                                == com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType
                                                        .EMPTY_ID
                                        ? null
                                        : com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType
                                                .getAssetMap()
                                                .getAsset(block);
                                return found == null || found.getId() == null ? "" : found.getId();
                            });
                        } catch (RuntimeException e) {
                            errors.accept("Could not work a rite for " + worker, e);
                        }
                    });
                }
            }
            case Action.Link link -> {
                UUID linker = actors == null ? playerId(self, commands) : actors.idOf(self, commands);
                for (Ref<EntityStore> target : targets(Target.LOOKED_AT, link.range(), self, commands)) {
                    UUID holder = actors == null ? playerId(target, commands) : actors.idOf(target, commands);
                    if (linker != null) {
                        links.link(
                                linker,
                                holder,
                                target,
                                System.currentTimeMillis() + link.time().toMillis());
                    }
                }
            }
            case Action.Curse curse -> {
                for (Ref<EntityStore> target : targets(curse.target(), curse.range(), self, commands)) {
                    UUID cursed = playerId(target, commands);
                    if (links.curses(cursed)) {
                        curses.accept(cursed, curse.afflictionId());
                    }
                }
            }
            case Action.Burst burst -> {
                String owner = owner(self, commands);
                int physical = DamageCause.getAssetMap().getIndex("Physical");
                for (Ref<EntityStore> target : targets(burst.target(), burst.range(), self, commands)) {
                    int stacks;
                    synchronized (marks) {
                        stacks = marks.take(owner, burst.markId(), target, System.currentTimeMillis());
                    }
                    double amount = net.ofatech.helixcore.application.action.ActionService.burst(
                            burst.amount(), burst.perStack(), stacks);
                    if (net.ofatech.helixcore.application.action.ActionService.hurts(amount)) {
                        DamageSystems.executeDamage(
                                target, commands, new Damage(new Damage.EntitySource(self), physical, (float) amount));
                    }
                }
            }
            case Action.Cinematic cinematic -> {
                PlayerRef watcher = commands.getComponent(self, PlayerRef.getComponentType());
                if (watcher != null) {
                    shot(cinematic, position(self, commands)).sendTo(watcher);
                }
            }
            case Action.Shake shake -> {
                var effect = com.hypixel.hytale.server.core.asset.type.camera.CameraEffect.getAssetMap()
                        .getAsset(shake.effectId());
                if (effect == null) {
                    throw new IllegalArgumentException("The game has no camera effect " + shake.effectId());
                }
                List<Ref<EntityStore>> shaken = shake.target() == Target.SELF
                        ? List.of(self)
                        : targets(shake.target(), shake.range(), self, commands);
                for (Ref<EntityStore> target : shaken) {
                    PlayerRef watcher = commands.getComponent(target, PlayerRef.getComponentType());
                    if (watcher != null) {
                        watcher.getPacketHandler()
                                .writeNoCache(effect.createCameraShakePacket((float) shake.intensity()));
                    }
                }
            }
            case Action.Particles particles ->
                ParticleUtil.spawnParticleEffect(particles.effectId(), position(self, commands), commands);
            case Action.Sound sound -> {
                int event = SoundEvent.getAssetMap().getIndex(sound.soundId());
                if (event < 0) {
                    throw new IllegalArgumentException("The game has no sound " + sound.soundId());
                }
                Vector3d at = position(self, commands);
                SoundUtil.playSoundEvent3d(event, SoundCategory.SFX, at.x, at.y, at.z, commands);
            }
            case Action.Animation animation ->
                AnimationUtils.playAnimation(self, AnimationSlot.Action, animation.animationId(), true, commands);
            case Action.GiveItem give -> {
                if (com.hypixel.hytale.server.core.asset.type.item.config.Item.getAssetMap()
                                .getAsset(give.itemId())
                        == null) {
                    throw new IllegalArgumentException("The game has no item " + give.itemId());
                }
                var bag = com.hypixel.hytale.server.core.inventory.InventoryComponent.getCombined(
                        commands, self, com.hypixel.hytale.server.core.inventory.InventoryComponent.HOTBAR_FIRST);
                net.ofatech.helixcore.application.item.ItemRules.handOut(
                        new com.hypixel.hytale.server.core.inventory.ItemStack(
                                give.itemId(),
                                net.ofatech.helixcore.application.action.ActionService.given(give.quantity())),
                        stack -> bag.addItemStack(stack).getRemainder(),
                        left -> com.hypixel.hytale.server.core.inventory.ItemStack.isEmpty(left),
                        rest -> dropAtFeet(self, rest, commands));
            }
            case Action.EnterInstance enter -> {
                if (!com.hypixel.hytale.builtin.instances.InstancesPlugin.doesInstanceAssetExist(enter.instanceId())) {
                    throw new IllegalArgumentException("The game has no instance " + enter.instanceId());
                }
                var spawned = com.hypixel.hytale.builtin.instances.InstancesPlugin.get()
                        .spawnInstance(
                                enter.instanceId(),
                                commands.getExternalData().getWorld(),
                                new Transform(position(self, commands)));
                com.hypixel.hytale.builtin.instances.InstancesPlugin.teleportPlayerToLoadingInstance(
                        self, commands, spawned, null);
                spawned.whenComplete((world, failed) -> done.accept(failed == null && world != null));
            }
            case Action.LeaveInstance leave ->
                com.hypixel.hytale.builtin.instances.InstancesPlugin.exitInstance(self, commands)
                        .whenComplete((nothing, failed) -> done.accept(failed == null));
            default -> {
                // The rest is done by the services, not in the world.
            }
        }
    }

    // Who a mark belongs to: the holder's id, or for a creature that holds no powers, the entity itself.
    private String owner(Ref<EntityStore> self, CommandBuffer<EntityStore> commands) {
        UUID id = actors == null ? playerId(self, commands) : actors.idOf(self, commands);
        return id == null ? "entity:" + System.identityHashCode(self) : id.toString();
    }

    private static UUID playerId(Ref<EntityStore> entity, CommandBuffer<EntityStore> commands) {
        PlayerRef player = commands.getComponent(entity, PlayerRef.getComponentType());
        return player == null ? null : player.getUuid();
    }

    private static Vector3d position(Ref<EntityStore> entity, CommandBuffer<EntityStore> commands) {
        TransformComponent transform = commands.getComponent(entity, TransformComponent.getComponentType());
        if (transform == null) {
            throw new IllegalStateException("The entity has no position");
        }
        return transform.getPosition();
    }

    // Only living things: the game's search also finds dropped items and projectiles.
    // The marks of a reaction met on a target: it is hurt, takes the status, and the player is told.
    private void happen(
            net.ofatech.helixcore.domain.model.action.Reaction reaction,
            Ref<EntityStore> target,
            Ref<EntityStore> self,
            CommandBuffer<EntityStore> commands) {
        if (reaction.damage() > 0) {
            DamageSystems.executeDamage(
                    target,
                    commands,
                    new Damage(
                            new Damage.EntitySource(self),
                            DamageCause.getAssetMap().getIndex("Physical"),
                            (float) reaction.damage()));
        }
        UUID holder = actors == null ? playerId(target, commands) : actors.idOf(target, commands);
        if (holder != null && reaction.status().isPresent()) {
            statuses.accept(holder, reaction.status().get());
        }
        UUID player = actors == null ? playerId(self, commands) : actors.idOf(self, commands);
        if (player != null) {
            reacted.accept(player, reaction);
        }
    }

    // The keyframes of a shot around a place: each looks at the player's head.
    private static com.hypixel.hytale.server.core.modules.camera.CameraSequenceBuilder shot(
            Action.Cinematic cinematic, Vector3d at) {
        var builder = new com.hypixel.hytale.server.core.modules.camera.CameraSequenceBuilder();
        var ease = com.hypixel.hytale.protocol.EasingType.QuadInOut;
        Vector3d head = new Vector3d(at.x, at.y + 1.6, at.z);
        for (net.ofatech.helixcore.application.action.ActionService.Frame frame :
                net.ofatech.helixcore.application.action.ActionService.shot(
                        cinematic.shot(),
                        at.x,
                        at.y,
                        at.z,
                        cinematic.distance(),
                        cinematic.time().toMillis())) {
            builder.keyframeLookingAt(new Vector3d(frame.x(), frame.y(), frame.z()), head, frame.seconds(), ease);
        }
        return builder;
    }

    private List<Ref<EntityStore>> targets(
            Target target, double range, Ref<EntityStore> self, CommandBuffer<EntityStore> commands) {
        List<Ref<EntityStore>> found = new ArrayList<>();
        switch (target) {
            case SELF -> found.add(self);
            case LOOKED_AT -> {
                Ref<EntityStore> looked = TargetUtil.getTargetEntity(self, (float) range, commands);
                if (looked != null) {
                    found.add(looked);
                }
            }
            case AROUND, CREATURES_AROUND ->
                found.addAll(TargetUtil.getAllEntitiesInSphere(position(self, commands), range, commands));
            case LINKED -> {
                UUID id = actors == null ? playerId(self, commands) : actors.idOf(self, commands);
                if (id != null) {
                    links.linked(id, System.currentTimeMillis(), Ref::isValid)
                            .filter(to -> to.getStore() == self.getStore())
                            .ifPresent(found::add);
                }
            }
            case GROUP -> {
                UUID id = actors == null ? null : actors.idOf(self, commands);
                Vector3d here = position(self, commands);
                for (UUID member : id == null ? java.util.Set.<UUID>of() : companions.apply(id)) {
                    Ref<EntityStore> other = actors.ref(member);
                    TransformComponent place = other == null || other.getStore() != self.getStore()
                            ? null
                            : commands.getComponent(other, TransformComponent.getComponentType());
                    if (place != null
                            && net.ofatech.helixcore.application.action.ActionService.inRange(
                                    place.getPosition().distance(here), range)) {
                        found.add(other);
                    }
                }
            }
        }
        found.removeIf(entity -> entity == null
                || !entity.isValid()
                || !net.ofatech.helixcore.application.action.ActionService.reaches(
                        target,
                        entity.equals(self),
                        commands.getComponent(entity, EntityStatMap.getComponentType()) != null,
                        commands.getComponent(entity, PlayerRef.getComponentType()) != null));
        return found;
    }

    /** Not the game's own drop: that one reads as the player dropping it, and another mod may refuse it. */
    private static void dropAtFeet(
            Ref<EntityStore> self,
            com.hypixel.hytale.server.core.inventory.ItemStack stack,
            CommandBuffer<EntityStore> commands) {
        var drop = com.hypixel.hytale.server.core.modules.entity.item.ItemComponent.generateItemDrop(
                commands,
                stack,
                new Vector3d(position(self, commands)),
                com.hypixel.hytale.math.vector.Rotation3f.IDENTITY,
                0,
                0,
                0);
        if (drop != null) {
            drop.getComponent(com.hypixel.hytale.server.core.modules.entity.item.ItemComponent.getComponentType())
                    .setPickupDelay(
                            com.hypixel.hytale.server.core.modules.entity.item.ItemComponent.PICKUP_DELAY_DROPPED);
            commands.addEntity(drop, com.hypixel.hytale.component.AddReason.SPAWN);
        }
    }
}
