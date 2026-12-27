package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemGroupDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatValue;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.creature.ActorRules;
import net.ofatech.helixcore.application.group.CreatureHarm;
import net.ofatech.helixcore.application.summon.Strikes;
import net.ofatech.helixcore.domain.model.individual.Individual.Lived;
import net.ofatech.helixcore.domain.ports.ActorFacts;
import net.ofatech.helixcore.domain.ports.Nearby;

/**
 * Who holds powers in the world: every player, and the NPCs whose role is a registered creature. NPCs are followed
 * as they enter and leave the world, and everything that looks up a holder's entity goes through here, so the same
 * code serves players and NPCs.
 */
public final class HytaleActors implements ActorFacts, Nearby {

    /** Told of a creature that entered the world. */
    @FunctionalInterface
    public interface Appeared {
        /**
         * @param saved its saved level and memory
         * @param wild whether it is a wild creature
         * @return the level and memory to save on it
         */
        Lived appeared(UUID id, String role, Lived saved, String world, boolean wild);
    }

    private final Map<UUID, Ref<EntityStore>> npcs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> fought = new ConcurrentHashMap<>();
    private volatile Predicate<String> known = role -> false;
    private volatile Appeared appeared = (id, role, saved, world, wild) -> saved;
    private volatile Consumer<UUID> left = id -> {};
    private volatile Grown grown = (id, ref, commands) -> {};

    /** Told of a creature after it appeared, to give it what depends on where it is. */
    @FunctionalInterface
    public interface Grown {
        void grow(UUID id, Ref<EntityStore> ref, CommandBuffer<EntityStore> commands);
    }

    private volatile BiConsumer<UUID, UUID> bodyCame = (body, record) -> {};
    private volatile Consumer<UUID> bodyWent = body -> {};

    /** Told of each loaded body that has a saved record, and of each tracked body that goes. */
    public void onRecordBody(BiConsumer<UUID, UUID> came, Consumer<UUID> went) {
        this.bodyCame = came;
        this.bodyWent = went;
    }

    /** A body got a saved record: it is tracked whatever its role, so what the record gives reaches it. */
    void follow(UUID body, Ref<EntityStore> ref, UUID record) {
        npcs.put(body, ref);
        bodyCame.accept(body, record);
    }

    /** A body was given what its record holds after it had appeared, so whoever was told is told again. */
    void reappeared(UUID body, String role, Lived kept, String world) {
        if (known.test(role)) {
            appeared.appeared(body, role, kept, world, false);
        }
    }

    public void onGrown(Grown grown) {
        this.grown = grown;
    }

    /**
     * @param known whether NPCs of a role are creatures
     * @param appeared called with the entity id and role of a creature that entered the world
     * @param left called with the entity id of a creature that left it
     */
    public void bind(Predicate<String> known, Appeared appeared, Consumer<UUID> left) {
        this.known = known;
        this.appeared = appeared;
        this.left = left;
    }

    /**
     * @param id a holder's id
     * @return whether it is an NPC in the world, not a player; what an NPC holds is never saved
     */
    public boolean isNpc(UUID id) {
        return npcs.containsKey(id);
    }

    /**
     * @param id a holder's id
     * @return the holder's entity, or {@code null} if it is not in a world
     */
    public Ref<EntityStore> ref(UUID id) {
        Ref<EntityStore> npc = npcs.get(id);
        if (npc != null) {
            return npc.isValid() ? npc : null;
        }
        PlayerRef player = Universe.get().getPlayer(id);
        Ref<EntityStore> entity = player == null ? null : player.getReference();
        return entity == null || !entity.isValid() ? null : entity;
    }

    /**
     * Queues work on the thread of a holder's world. It is skipped if the holder has left that world by then.
     *
     * @return false if the holder is in no world, or in one that is closing
     */
    public boolean inWorld(PlayerId holder, Runnable work) {
        Ref<EntityStore> entity = ref(holder.value());
        if (entity == null) {
            return false;
        }
        try {
            entity.getStore().getExternalData().getWorld().execute(() -> {
                if (entity.isValid()) {
                    work.run();
                }
            });
            return true;
        } catch (RuntimeException e) {
            // Hytale refuses work for a world that is closing.
            return false;
        }
    }

    /**
     * @param entity an entity
     * @param accessor where to read its components
     * @return the holder's id: a player's, or a followed NPC's; {@code null} for anything else
     */
    public UUID idOf(Ref<EntityStore> entity, ComponentAccessor<EntityStore> accessor) {
        if (entity == null || !entity.isValid()) {
            return null;
        }
        PlayerRef player = accessor.getComponent(entity, PlayerRef.getComponentType());
        if (player != null) {
            return player.getUuid();
        }
        if (npcs.isEmpty()) {
            return null;
        }
        UUIDComponent id = accessor.getComponent(entity, UUIDComponent.getComponentType());
        return id != null && npcs.containsKey(id.getUuid()) ? id.getUuid() : null;
    }

    @Override
    public boolean fighting(PlayerId actor) {
        return ActorRules.fighting(fought.getOrDefault(actor.value(), 0L), System.currentTimeMillis());
    }

    @Override
    public double healthFraction(PlayerId actor) {
        Ref<EntityStore> entity = ref(actor.value());
        if (entity == null) {
            return 1;
        }
        World world = entity.getStore().getExternalData().getWorld();
        try {
            return world.isInThread()
                    ? health(entity)
                    : CompletableFuture.supplyAsync(() -> health(entity), world).get(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 1;
        } catch (ExecutionException | TimeoutException e) {
            return 1;
        }
    }

    @Override
    public Set<UUID> near(UUID center, Collection<UUID> others, double radius) {
        Ref<EntityStore> middle = ref(center);
        if (middle == null || others.isEmpty()) {
            return Set.of();
        }
        World world = middle.getStore().getExternalData().getWorld();
        try {
            return world.isInThread()
                    ? within(middle, others, radius)
                    : CompletableFuture.supplyAsync(() -> within(middle, others, radius), world)
                            .get(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Set.of();
        } catch (ExecutionException | TimeoutException e) {
            return Set.of();
        }
    }

    private Set<UUID> within(Ref<EntityStore> middle, Collection<UUID> others, double radius) {
        ActorRules.Spot here = spot(middle);
        return here == null ? new HashSet<>() : ActorRules.near(here, others, other -> spot(ref(other)), radius);
    }

    private static ActorRules.Spot spot(Ref<EntityStore> entity) {
        TransformComponent at = entity == null || !entity.isValid()
                ? null
                : entity.getStore().getComponent(entity, TransformComponent.getComponentType());
        return at == null
                ? null
                : new ActorRules.Spot(entity.getStore(), at.getPosition().x, at.getPosition().y, at.getPosition().z);
    }

    /**
     * @param harm whether a hit does no harm, as the groups of whoever answers for it say
     * @return the system that takes away such damage, before anything reads how much it is; register it once
     */
    public DamageEventSystem protection(CreatureHarm<Ref<EntityStore>> harm) {
        return new Protection(harm);
    }

    private final class Protection extends DamageEventSystem {

        private final CreatureHarm<Ref<EntityStore>> harm;

        Protection(CreatureHarm<Ref<EntityStore>> harm) {
            this.harm = harm;
        }

        // Not in the filter group but before all of it, so shared pain, traits and thorns see a hit of nothing.
        @Nonnull
        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            DamageModule damage = DamageModule.get();
            return damage == null || damage.getGatherDamageGroup() == null || damage.getFilterDamageGroup() == null
                    ? Set.of()
                    : Set.of(
                            new SystemGroupDependency<>(Order.AFTER, damage.getGatherDamageGroup()),
                            new SystemGroupDependency<>(Order.BEFORE, damage.getFilterDamageGroup()));
        }

        @Nonnull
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
            if (!(damage.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            PlayerRef hurt = chunk.getComponent(index, PlayerRef.getComponentType());
            UUIDComponent victim = chunk.getComponent(index, UUIDComponent.getComponentType());
            Ref<EntityStore> attacker = source.getRef();
            if (victim == null || attacker == null || !attacker.isValid()) {
                return;
            }
            PlayerRef hitter = store.getComponent(attacker, PlayerRef.getComponentType());
            UUIDComponent body = store.getComponent(attacker, UUIDComponent.getComponentType());
            UUID player = hitter == null ? null : hitter.getUuid();
            UUID id = body == null ? null : body.getUuid();
            boolean spared = hurt != null
                    ? harm.spared(player, attacker, id, hurt.getUuid())
                    : harm.sparedCreature(
                            player,
                            attacker,
                            id,
                            chunk.getReferenceTo(index),
                            victim.getUuid(),
                            () -> store.getExternalData()
                                    .getWorld()
                                    .getWorldConfig()
                                    .isPvpEnabled());
            if (spared) {
                damage.setAmount(0);
            }
        }
    }

    private static double health(Ref<EntityStore> entity) {
        EntityStatMap stats =
                entity.isValid() ? entity.getStore().getComponent(entity, EntityStatMap.getComponentType()) : null;
        EntityStatValue health = stats == null ? null : stats.get(DefaultEntityStatTypes.getHealth());
        return health == null ? 1 : ActorRules.healthFraction(health.get(), health.getMax());
    }

    /**
     * @param memory where a creature's level is saved
     * @return the system that follows creatures entering and leaving the world; register it once
     */
    public RefSystem<EntityStore> tracker(HytaleCreatureMemory memory, HytaleSummons summons) {
        return new Tracker(memory, summons);
    }

    /**
     * @return the system that notes when a creature hurts something or is hurt; register it once
     */
    public DamageEventSystem fights() {
        return new Fights();
    }

    /** Told of a creature a player hurt, with the part of its full health the hit took. */
    @FunctionalInterface
    public interface Hurt {
        void hurt(UUID creature, UUID player, double part);
    }

    /**
     * @param attacked told of a creature that hurt a player, and the player
     * @param owner the player a creature that is not a player strikes for, or {@code null}
     * @return the system that hears players and creatures hurting each other, after armour and protection; register it
     *     once
     */
    public DamageEventSystem hits(
            Hurt hurt, BiConsumer<UUID, UUID> attacked, BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> owner) {
        return new Hits(hurt, attacked, owner);
    }

    private final class Hits extends DamageEventSystem {

        private final Hurt hurt;
        private final BiConsumer<UUID, UUID> attacked;

        private final BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> owner;

        Hits(Hurt hurt, BiConsumer<UUID, UUID> attacked, BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> owner) {
            this.owner = owner;
            this.hurt = hurt;
            this.attacked = attacked;
        }

        @Nullable
        @Override
        public SystemGroup<EntityStore> getGroup() {
            DamageModule damage = DamageModule.get();
            return damage == null ? null : damage.getInspectDamageGroup();
        }

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return Query.and(EntityStatMap.getComponentType());
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands,
                @Nonnull Damage damage) {
            if (npcs.isEmpty()
                    || damage.isCancelled()
                    || damage.getAmount() <= 0
                    || !(damage.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> attacker = source.getRef();
            PlayerRef victim = chunk.getComponent(index, PlayerRef.getComponentType());
            if (victim != null) {
                UUIDComponent hitter = attacker == null || !attacker.isValid()
                        ? null
                        : store.getComponent(attacker, UUIDComponent.getComponentType());
                if (hitter != null && npcs.containsKey(hitter.getUuid())) {
                    attacked.accept(hitter.getUuid(), victim.getUuid());
                }
                return;
            }
            UUIDComponent id = chunk.getComponent(index, UUIDComponent.getComponentType());
            PlayerRef player = attacker == null || !attacker.isValid()
                    ? null
                    : store.getComponent(attacker, PlayerRef.getComponentType());
            if (id == null || !npcs.containsKey(id.getUuid())) {
                return;
            }
            UUID by = Strikes.answersFor(
                    player == null ? null : player.getUuid(),
                    attacker != null && attacker.isValid() ? attacker : null,
                    body -> owner.apply(body, store));
            if (by == null) {
                return;
            }
            EntityStatValue health =
                    chunk.getComponent(index, EntityStatMap.getComponentType()).get(DefaultEntityStatTypes.getHealth());
            double part = health == null ? 0 : ActorRules.hitPart(damage.getAmount(), health.getMax());
            hurt.hurt(id.getUuid(), by, part);
        }
    }

    private final class Tracker extends RefSystem<EntityStore> {

        private final HytaleCreatureMemory memory;
        private final HytaleSummons summons;

        Tracker(HytaleCreatureMemory memory, HytaleSummons summons) {
            this.memory = memory;
            this.summons = summons;
        }

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return NPCComponent.getComponentType();
        }

        @Override
        public void onEntityAdded(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull AddReason reason,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            NPCComponent npc = commands.getComponent(ref, NPCComponent.getComponentType());
            UUIDComponent id = commands.getComponent(ref, UUIDComponent.getComponentType());
            String role = npc == null ? null : HytaleAdopted.role(ref, npc, commands);
            if (id == null || role == null) {
                return;
            }
            HytaleSummons.Mark mark = commands.getComponent(ref, summons.mark());
            if (mark != null && mark.record != null) {
                follow(id.getUuid(), ref, mark.record);
            }
            if (!known.test(role)) {
                return;
            }
            npcs.put(id.getUuid(), ref);
            boolean wild = mark == null || mark.adopted && mark.record == null && !mark.member;
            String world = store.getExternalData().getWorld().getName();
            memory.update(
                    id.getUuid(),
                    ref,
                    commands,
                    (saved, townsperson) -> appeared.appeared(id.getUuid(), role, saved, world, wild && !townsperson));
            grown.grow(id.getUuid(), ref, commands);
        }

        @Override
        public void onEntityRemove(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull RemoveReason reason,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            if (npcs.isEmpty()) {
                return;
            }
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            if (id != null && npcs.remove(id.getUuid()) != null) {
                fought.remove(id.getUuid());
                left.accept(id.getUuid());
                bodyWent.accept(id.getUuid());
            }
        }
    }

    private final class Fights extends DamageEventSystem {

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return Query.and(EntityStatMap.getComponentType());
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands,
                @Nonnull Damage damage) {
            if (npcs.isEmpty()) {
                return;
            }
            long now = System.currentTimeMillis();
            UUIDComponent hurt = chunk.getComponent(index, UUIDComponent.getComponentType());
            if (hurt != null && npcs.containsKey(hurt.getUuid())) {
                fought.put(hurt.getUuid(), now);
            }
            if (damage.getSource() instanceof Damage.EntitySource source) {
                Ref<EntityStore> attacker = source.getRef();
                UUIDComponent hitter = attacker == null || !attacker.isValid()
                        ? null
                        : store.getComponent(attacker, UUIDComponent.getComponentType());
                if (hitter != null && npcs.containsKey(hitter.getUuid())) {
                    fought.put(hitter.getUuid(), now);
                }
            }
        }
    }
}
