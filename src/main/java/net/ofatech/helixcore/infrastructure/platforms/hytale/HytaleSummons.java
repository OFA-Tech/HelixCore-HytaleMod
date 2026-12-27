package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.component.ComponentType;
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
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathSystems;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.role.support.DisplayNameSupport;
import com.hypixel.hytale.server.npc.role.support.MarkedEntitySupport;
import com.hypixel.hytale.server.spawning.SpawnLineage;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.progress.SignalService;
import net.ofatech.helixcore.application.summon.Assisting;
import net.ofatech.helixcore.application.summon.Bodies;
import net.ofatech.helixcore.application.summon.Leash;
import net.ofatech.helixcore.application.summon.Stances;
import net.ofatech.helixcore.application.summon.Strikes;
import net.ofatech.helixcore.domain.ports.Summoner;
import org.joml.Vector3d;

/**
 * Summons and kills in the game.
 *
 * <p>The game has no "fights for this player" mechanic, so a summon is put on its owner's side with two things the
 * game does have: owner and summon share a spawn lineage, which NPCs treat as friendly, and whatever the owner
 * hits is set as the summon's locked target, which roles that read that slot attack. Both follow from reading the
 * server's code and have not been seen working.
 */
public final class HytaleSummons implements Summoner {

    // The target slot spawn beacons use to aim NPCs at a player.
    static final String TARGET_SLOT = "LockedTarget";

    // Leash and shared damage of each kind of summon, as its bond says.
    private final Map<String, double[]> bonds = new ConcurrentHashMap<>();
    // Owners who told their summons to attack nothing.
    private final Set<UUID> passive = ConcurrentHashMap.newKeySet();

    private final ComponentType<EntityStore, Mark> type;
    private final Bodies<Ref<EntityStore>> bodies;
    private volatile Stances stances = new Stances();
    private final BiConsumer<String, Throwable> errors;
    private final Strikes steering;
    /**
     * @param bodies which body of each summon is the live one
     * @param errors receives what went wrong while spawning or steering a summon
     */
    public HytaleSummons(
            ComponentRegistryProxy<EntityStore> registry,
            Bodies<Ref<EntityStore>> bodies,
            BiConsumer<String, Throwable> errors) {
        type = registry.registerComponent(Mark.class, "HelixCore_Summon", Mark.CODEC);
        this.bodies = bodies;
        this.errors = errors;
        this.steering = new Strikes(errors);
    }

    @Override
    public boolean spawn(PlayerId owner, Call call, BooleanSupplier wanted) {
        return HytalePlayers.ask(
                owner,
                (playerRef, entity, store, world) -> {
                    try {
                        TransformComponent transform =
                                store.getComponent(entity, TransformComponent.getComponentType());
                        int role = NPCPlugin.get().getIndex(call.role());
                        if (transform == null || role < 0 || !wanted.getAsBoolean()) {
                            return false;
                        }
                        Mark mark = new Mark(call.body(), call.record(), false);
                        var spawned = NPCPlugin.get()
                                .spawnEntity(
                                        store,
                                        role,
                                        new Vector3d(transform.getPosition()).add(1.5, 0, 0),
                                        transform.getRotation(),
                                        null,
                                        (npc, holder, into) -> {
                                            holder.putComponent(
                                                    UUIDComponent.getComponentType(), new UUIDComponent(call.body()));
                                            holder.putComponent(type, mark);
                                            if (call.name() != null) {
                                                DisplayNameSupport.setDisplayName(holder, call.name());
                                            }
                                        },
                                        null);
                        if (spawned == null) {
                            return false;
                        }
                        // Kept track of first: a body that exists is a call that happened, whatever fails after it.
                        bodies.add(owner, call, world.getName(), mark.token, spawned.first());
                        // The owner may have left in between, when there was nothing of theirs to take out yet.
                        if (!wanted.getAsBoolean()) {
                            bodies.dismiss(owner, call.body());
                            store.removeEntity(spawned.first(), RemoveReason.REMOVE);
                            return false;
                        }
                        String lineage = "helixcore:" + owner.value();
                        if (store.getComponent(entity, SpawnLineage.getComponentType()) == null) {
                            store.putComponent(entity, SpawnLineage.getComponentType(), new SpawnLineage(lineage));
                        }
                        store.putComponent(spawned.first(), SpawnLineage.getComponentType(), new SpawnLineage(lineage));
                        return true;
                    } catch (RuntimeException e) {
                        errors.accept("Could not call " + call.summonId() + " for " + playerRef.getUsername(), e);
                        return bodies.out(owner, call.summonId()).stream()
                                .anyMatch(body -> body.body().equals(call.body()));
                    }
                },
                false);
    }

    @Override
    public Optional<PlayerId> owner(UUID body) {
        return bodies.owner(body);
    }

    @Override
    public boolean unread(UUID body) {
        return bodies.unread(body);
    }

    @Override
    public int active(PlayerId owner, String summonId) {
        return bodies.active(owner, summonId);
    }

    @Override
    public List<Summoner.Out> out(PlayerId owner, String summonId) {
        return bodies.out(owner, summonId);
    }

    @Override
    public void bind(String summonId, double leash, double sharedDamage) {
        bonds.put(summonId, new double[] {leash, sharedDamage});
    }

    @Override
    public void passive(PlayerId owner, boolean quiet) {
        if (quiet) {
            passive.add(owner.value());
        } else {
            passive.remove(owner.value());
        }
    }

    @Override
    public void recall(PlayerId owner) {
        bring(owner, true);
    }

    @Override
    public void tick() {
        if (Leash.watches(bonds.values())) {
            bodies.owners().forEach(owner -> bring(owner, false));
        }
    }

    // Brings a player's summons to their side: all of them for a recall, or only those past their own leash. A
    // summon in another world stays where it is.
    private void bring(PlayerId owner, boolean recall) {
        HytalePlayers.tell(owner, (playerRef, entity, store, world) -> {
            try {
                TransformComponent at = store.getComponent(entity, TransformComponent.getComponentType());
                if (at == null) {
                    return null;
                }
                Leash.bring(
                        bodies.loaded(owner),
                        summon -> summon.ref().isValid()
                                && summon.ref().getStore() == store
                                && (recall || !stances.keepsAway(body(summon.ref(), store))),
                        summon -> {
                            var where = store.getComponent(summon.ref(), TransformComponent.getComponentType());
                            return where == null ? 0 : where.getPosition().distance(at.getPosition());
                        },
                        summon -> bond(summon.summonId())[0],
                        recall,
                        summon -> {
                            stances.recalled(body(summon.ref(), store));
                            store.putComponent(
                                    summon.ref(),
                                    com.hypixel.hytale.server.core.modules.entity.teleport.Teleport.getComponentType(),
                                    new com.hypixel.hytale.server.core.modules.entity.teleport.Teleport(
                                            new Vector3d(at.getPosition()).add(1.5, 0, 0), at.getRotation()));
                        });
            } catch (RuntimeException e) {
                errors.accept("Could not bring the summons of " + playerRef.getUsername() + " back", e);
            }
            return null;
        });
    }

    /** The orders single creatures are under, which fighting and the leash respect. */
    public void stances(Stances stances) {
        this.stances = stances;
    }

    private static UUID body(Ref<EntityStore> entity, Store<EntityStore> store) {
        var id = store.getComponent(entity, com.hypixel.hytale.server.core.entity.UUIDComponent.getComponentType());
        return id == null ? new UUID(0, 0) : id.getUuid();
    }

    @Override
    public void rename(PlayerId owner, UUID record, String name) {
        bodies.rename(owner, record, name)
                .ifPresent(entity -> later(entity, "rename a summon", store -> {
                    DisplayNameSupport.setDisplayName(entity, name, true, store);
                }));
    }

    @Override
    public void dismiss(PlayerId owner, UUID body) {
        bodies.dismiss(owner, body).ifPresent(this::remove);
    }

    @Override
    public void dismiss(PlayerId owner) {
        bodies.dismiss(owner).forEach(this::remove);
    }

    // Not a death: no drops and no kill for anybody.
    private void remove(Ref<EntityStore> entity) {
        later(entity, "send a summon away", store -> store.removeEntity(entity, RemoveReason.REMOVE));
    }

    private void later(Ref<EntityStore> entity, String what, Consumer<Store<EntityStore>> work) {
        if (!entity.isValid()) {
            return;
        }
        Store<EntityStore> store = entity.getStore();
        try {
            store.getExternalData().getWorld().execute(() -> {
                try {
                    if (entity.isValid()) {
                        work.accept(store);
                    }
                } catch (RuntimeException e) {
                    errors.accept("Could not " + what, e);
                }
            });
        } catch (RuntimeException e) {
            // Its world is closing.
            errors.accept("Could not " + what, e);
        }
    }

    private double[] bond(String summonId) {
        return bonds.getOrDefault(summonId, new double[] {0, 0});
    }

    ComponentType<EntityStore, Mark> mark() {
        return type;
    }

    /**
     * @return the system that keeps one body per summon as bodies load and unload; register it once
     */
    public RefSystem<EntityStore> bodies() {
        return new Loading();
    }

    private final class Loading extends RefSystem<EntityStore> {

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return type;
        }

        @Override
        public void onEntityAdded(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull AddReason reason,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            // A new body is registered by the call that spawned it.
            Mark mark = commands.getComponent(ref, type);
            // An adopted creature is HytaleAdopted's to decide.
            if (reason != AddReason.LOAD || mark == null || mark.adopted) {
                return;
            }
            String world = store.getExternalData().getWorld().getName();
            switch (bodies.arrived(mark.body, mark.record, world, mark.token, ref)) {
                case REMOVE -> commands.removeEntity(ref, RemoveReason.REMOVE);
                case KEEP -> {
                    if (mark.record != null) {
                        DisplayNameSupport.setDisplayName(ref, bodies.name(mark.body), true, commands);
                    }
                }
                case LEAVE -> {}
            }
        }

        @Override
        public void onEntityRemove(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull RemoveReason reason,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            Mark mark = commands.getComponent(ref, type);
            if (mark != null) {
                bodies.left(mark.body, mark.token, reason == RemoveReason.UNLOAD);
            }
        }
    }

    /** What a summon's body carries so it can be told apart when it loads. */
    public static final class Mark implements Component<EntityStore> {

        static final BuilderCodec<Mark> CODEC = BuilderCodec.builder(Mark.class, Mark::new)
                .append(
                        new KeyedCodec<>("Body", Codec.STRING),
                        (mark, value) -> mark.body = UUID.fromString(value),
                        mark -> mark.body.toString())
                .add()
                .append(
                        new KeyedCodec<>("Record", Codec.STRING),
                        (mark, value) -> mark.record = value.isEmpty() ? null : UUID.fromString(value),
                        mark -> mark.record == null ? "" : mark.record.toString())
                .add()
                .append(
                        new KeyedCodec<>("Adopted", Codec.BOOLEAN),
                        (mark, value) -> mark.adopted = value,
                        mark -> mark.adopted)
                .add()
                .append(
                        new KeyedCodec<>("Barren", Codec.BOOLEAN),
                        (mark, value) -> mark.barren = value,
                        mark -> mark.barren)
                .add()
                .append(
                        new KeyedCodec<>("Member", Codec.BOOLEAN),
                        (mark, value) -> mark.member = value,
                        mark -> mark.member)
                .add()
                .build();

        UUID body = new UUID(0, 0);
        UUID record;
        boolean adopted;
        // Revived once, so it leaves no loot. It stays on the body after a release.
        boolean barren;
        // A tribe camp's body: without its record it is removed, not set free.
        boolean member;
        // Not saved: a body read from disk has a new one, a body the game only moves keeps it.
        Object token = new Object();

        private Mark() {}

        Mark(UUID body, UUID record, boolean adopted) {
            this.body = body;
            this.record = record;
            this.adopted = adopted;
        }

        @Override
        public Mark clone() {
            Mark copy = new Mark(body, record, adopted);
            copy.token = token;
            copy.barren = barren;
            copy.member = member;
            return copy;
        }
    }

    /**
     * Tells who killed what, for the player who dealt the killing blow.
     */
    public static final class Kills extends DeathSystems.OnDeathSystem {

        /** Hears a kill: who killed, the entity id of what died if it has one, and its NPC role or {@code player}. */
        @FunctionalInterface
        public interface Listener {
            void killed(UUID killer, @Nullable UUID victim, String what, SignalService.Details details);
        }

        private final Listener listener;

        private final BiConsumer<UUID, SignalService.Details> deaths;

        private final BiConsumer<String, Throwable> errors;

        private volatile java.util.function.BiConsumer<Ref<EntityStore>, UUID> byCreature = (killer, victim) -> {};

        /** @param listener hears of a player something other than a player killed: the killer's body and the victim */
        public void byCreature(java.util.function.BiConsumer<Ref<EntityStore>, UUID> listener) {
            byCreature = listener;
        }

        /**
         * @param listener hears kills made by players
         * @param deaths hears every player who died, whatever killed them
         */
        public Kills(
                Listener listener,
                BiConsumer<UUID, SignalService.Details> deaths,
                BiConsumer<String, Throwable> errors) {
            this.listener = listener;
            this.deaths = deaths;
            this.errors = errors;
        }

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
            // Apart, so that a death that cannot be counted does not lose the kill.
            try {
                died(ref, component, store);
            } catch (RuntimeException e) {
                errors.accept("Could not count a death", e);
            }
            try {
                killed(ref, component, store);
            } catch (RuntimeException e) {
                errors.accept("Could not count a kill", e);
            }
        }

        private void died(Ref<EntityStore> ref, DeathComponent component, Store<EntityStore> store) {
            PlayerRef dead = store.getComponent(ref, PlayerRef.getComponentType());
            Damage death = component.getDeathInfo();
            if (dead != null) {
                deaths.accept(
                        dead.getUuid(),
                        HytaleSignals.details(
                                death,
                                death != null && death.getSource() instanceof Damage.EntitySource by
                                        ? by.getRef()
                                        : null,
                                store));
            }
        }

        private void killed(Ref<EntityStore> ref, DeathComponent component, Store<EntityStore> store) {
            Damage death = component.getDeathInfo();
            if (death == null || !(death.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> killer = source.getRef();
            PlayerRef player = killer == null || !killer.isValid()
                    ? null
                    : store.getComponent(killer, PlayerRef.getComponentType());
            PlayerRef victim = store.getComponent(ref, PlayerRef.getComponentType());
            var kill = Strikes.kill(
                    killer != null && killer.isValid(), player != null, ref.equals(killer), victim != null);
            if (kill == Strikes.Kill.OF_A_PLAYER_BY_A_CREATURE) {
                byCreature.accept(killer, victim.getUuid());
            }
            if (kill != Strikes.Kill.BY_A_PLAYER) {
                return;
            }
            NPCComponent npc = store.getComponent(ref, NPCComponent.getComponentType());
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            String what = Strikes.what(
                    npc == null ? null : HytaleAdopted.role(ref, npc, store),
                    store.getComponent(ref, PlayerRef.getComponentType()) != null);
            listener.killed(
                    player.getUuid(), id == null ? null : id.getUuid(), what, HytaleSignals.details(death, ref, store));
        }
    }

    /**
     * @return the system that points a player's summons at whatever the player hits; register it once
     */
    // A summon that shares its pain: its owner takes that part of the hit in its place.
    private void share(
            Ref<EntityStore> target, Store<EntityStore> store, CommandBuffer<EntityStore> commands, Damage damage) {
        var owned = bodies.of(target).orElse(null);
        double shared = owned == null ? 0 : bond(owned.summonId())[1];
        if (!Leash.shares(shared, damage.isCancelled(), damage.getAmount())) {
            return;
        }
        PlayerRef owner = com.hypixel.hytale.server.core.universe.Universe.get()
                .getPlayer(owned.owner().value());
        Ref<EntityStore> body = owner == null ? null : owner.getReference();
        if (body == null || !body.isValid() || body.getStore() != store) {
            return;
        }
        float amount = damage.getAmount();
        float passed = Leash.passed(amount, shared);
        damage.setAmount(amount - passed);
        com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems.executeDamage(
                body, commands, new Damage(damage.getSource(), damage.getDamageCauseIndex(), passed));
    }

    private static void aim(Ref<EntityStore> summon, Ref<EntityStore> target, Store<EntityStore> store) {
        if (Assisting.aims(summon, target, one -> one.isValid() && one.getStore() == store)) {
            MarkedEntitySupport.get(summon, store).setMarkedEntity(TARGET_SLOT, target);
        }
    }

    /** @param spared whether the first may not hurt the second; summons are not pointed at such a player */
    public DamageEventSystem assist(java.util.function.BiPredicate<UUID, UUID> spared) {
        return new Assist(spared);
    }

    private final class Assist extends DamageEventSystem {

        private final Assisting assists;

        Assist(java.util.function.BiPredicate<UUID, UUID> spared) {
            this.assists = new Assisting(passive::contains, spared);
        }

        @Nullable
        @Override
        public SystemGroup<EntityStore> getGroup() {
            DamageModule damage = DamageModule.get();
            return damage == null ? null : damage.getFilterDamageGroup();
        }

        @Nonnull
        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            DamageModule damage = DamageModule.get();
            return damage == null || damage.getGatherDamageGroup() == null
                    ? Set.of()
                    : Set.of(new SystemGroupDependency<>(Order.AFTER, damage.getGatherDamageGroup()));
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
            if (bodies.isEmpty()) {
                return;
            }
            Ref<EntityStore> target = chunk.getReferenceTo(index);
            if (target == null) {
                return;
            }
            share(target, store, commands, damage);
            if (!(damage.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> attacker = source.getRef();
            if (attacker == null || !attacker.isValid() || attacker.equals(target)) {
                return;
            }
            PlayerRef player = store.getComponent(attacker, PlayerRef.getComponentType());
            PlayerRef hurt = chunk.getComponent(index, PlayerRef.getComponentType());
            steering.steering(() -> {
                var ofAttacker = bodies.of(attacker).orElse(null);
                assists.steer(
                        player == null ? null : player.getUuid(),
                        hurt == null ? null : hurt.getUuid(),
                        ofAttacker == null ? null : ofAttacker.owner().value(),
                        attacker,
                        target,
                        owner -> bodies.loaded(PlayerId.of(owner)).stream()
                                .map(summon -> summon.ref())
                                .filter(summon -> !summon.isValid() || stances.joins(body(summon, store)))
                                .toList(),
                        owner -> bodies.loaded(PlayerId.of(owner)).stream()
                                .map(summon -> summon.ref())
                                .filter(summon -> !summon.isValid() || stances.defends(body(summon, store)))
                                .toList(),
                        (summon, at) -> aim(summon, at, store));
            });
        }
    }
}
