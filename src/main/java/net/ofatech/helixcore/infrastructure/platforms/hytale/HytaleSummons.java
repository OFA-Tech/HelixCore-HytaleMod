package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemGroupDependency;
import com.hypixel.hytale.component.query.Query;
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
import com.hypixel.hytale.server.npc.role.support.MarkedEntitySupport;
import com.hypixel.hytale.server.spawning.SpawnLineage;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.progress.SignalService;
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
    private static final String TARGET_SLOT = "LockedTarget";

    private record Out(String summonId, Ref<EntityStore> entity, double leash, double sharedDamage) {}

    /** Whose a summon is, for the hits it takes. */
    private record Owned(UUID owner, Out summon) {}

    // Leash and shared damage of each kind of summon, as its bond says.
    private final Map<String, double[]> bonds = new ConcurrentHashMap<>();
    private final Map<Ref<EntityStore>, Owned> owners = new ConcurrentHashMap<>();
    // Owners who told their summons to attack nothing.
    private final Set<UUID> passive = ConcurrentHashMap.newKeySet();

    private final Map<UUID, List<Out>> out = new ConcurrentHashMap<>();
    private final BiConsumer<String, Throwable> errors;
    private volatile boolean assisting = true;

    /**
     * @param errors receives what went wrong while spawning or steering a summon
     */
    public HytaleSummons(BiConsumer<String, Throwable> errors) {
        this.errors = errors;
    }

    @Override
    public boolean spawn(PlayerId owner, String summonId, String role) {
        return HytalePlayers.ask(
                owner,
                (playerRef, entity, store, world) -> {
                    try {
                        TransformComponent transform =
                                store.getComponent(entity, TransformComponent.getComponentType());
                        if (transform == null) {
                            return false;
                        }
                        var spawned = NPCPlugin.get()
                                .spawnNPC(
                                        store,
                                        role,
                                        null,
                                        new Vector3d(transform.getPosition()).add(1.5, 0, 0),
                                        transform.getRotation());
                        if (spawned == null) {
                            return false;
                        }
                        String lineage = "helixcore:" + owner.value();
                        if (store.getComponent(entity, SpawnLineage.getComponentType()) == null) {
                            store.putComponent(entity, SpawnLineage.getComponentType(), new SpawnLineage(lineage));
                        }
                        store.putComponent(spawned.first(), SpawnLineage.getComponentType(), new SpawnLineage(lineage));
                        double[] bond = bonds.getOrDefault(summonId, new double[] {0, 0});
                        Out called = new Out(summonId, spawned.first(), bond[0], bond[1]);
                        out.computeIfAbsent(owner.value(), id -> new CopyOnWriteArrayList<>())
                                .add(called);
                        owners.put(spawned.first(), new Owned(owner.value(), called));
                        return true;
                    } catch (RuntimeException e) {
                        errors.accept("Could not call " + summonId + " for " + playerRef.getUsername(), e);
                        return false;
                    }
                },
                false);
    }

    @Override
    public int active(PlayerId owner, String summonId) {
        List<Out> mine = out.getOrDefault(owner.value(), List.of());
        mine.removeIf(summon -> {
            if (summon.entity().isValid()) {
                return false;
            }
            owners.remove(summon.entity());
            return true;
        });
        return (int) mine.stream()
                .filter(summon -> summon.summonId().equals(summonId))
                .count();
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
        bring(owner, 0);
    }

    @Override
    public void tick() {
        for (Map.Entry<UUID, List<Out>> entry : out.entrySet()) {
            if (entry.getValue().stream().anyMatch(summon -> summon.leash() > 0)) {
                bring(PlayerId.of(entry.getKey()), -1);
            }
        }
    }

    // Brings a player's summons to their side: all of them for a recall (farther than 0), or with -1 only
    // those past their own leash. A summon in another world stays where it is.
    private void bring(PlayerId owner, double fartherThan) {
        HytalePlayers.tell(owner, (playerRef, entity, store, world) -> {
            try {
                TransformComponent at = store.getComponent(entity, TransformComponent.getComponentType());
                if (at == null) {
                    return null;
                }
                for (Out summon : out.getOrDefault(owner.value(), List.of())) {
                    Ref<EntityStore> ref = summon.entity();
                    double limit = fartherThan < 0 ? summon.leash() : fartherThan;
                    if (!ref.isValid() || ref.getStore() != store || (fartherThan < 0 && limit <= 0)) {
                        continue;
                    }
                    TransformComponent where = store.getComponent(ref, TransformComponent.getComponentType());
                    if (where != null && where.getPosition().distance(at.getPosition()) > limit) {
                        store.putComponent(
                                ref,
                                com.hypixel.hytale.server.core.modules.entity.teleport.Teleport.getComponentType(),
                                new com.hypixel.hytale.server.core.modules.entity.teleport.Teleport(
                                        new Vector3d(at.getPosition()).add(1.5, 0, 0), at.getRotation()));
                    }
                }
            } catch (RuntimeException e) {
                errors.accept("Could not bring the summons of " + playerRef.getUsername() + " back", e);
            }
            return null;
        });
    }

    @Override
    public void dismiss(PlayerId owner) {
        List<Out> mine = out.remove(owner.value());
        if (mine == null) {
            return;
        }
        for (Out summon : mine) {
            Ref<EntityStore> entity = summon.entity();
            owners.remove(entity);
            if (entity.isValid()) {
                Store<EntityStore> store = entity.getStore();
                store.getExternalData().getWorld().execute(() -> {
                    try {
                        if (entity.isValid()) {
                            store.removeEntity(entity, RemoveReason.REMOVE);
                        }
                    } catch (RuntimeException e) {
                        errors.accept("Could not send " + summon.summonId() + " away", e);
                    }
                });
            }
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
            if (player == null || killer.equals(ref)) {
                return;
            }
            NPCComponent npc = store.getComponent(ref, NPCComponent.getComponentType());
            com.hypixel.hytale.server.core.entity.UUIDComponent id =
                    store.getComponent(ref, com.hypixel.hytale.server.core.entity.UUIDComponent.getComponentType());
            String what = npc != null && npc.getNPCTypeId() != null
                    ? npc.getNPCTypeId()
                    : store.getComponent(ref, PlayerRef.getComponentType()) != null ? "player" : "";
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
        Owned owned = owners.get(target);
        if (owned == null || owned.summon().sharedDamage() <= 0 || damage.getAmount() <= 0 || damage.isCancelled()) {
            return;
        }
        PlayerRef owner = com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(owned.owner());
        Ref<EntityStore> body = owner == null ? null : owner.getReference();
        if (body == null || !body.isValid() || body.getStore() != store) {
            return;
        }
        float amount = damage.getAmount();
        float passed = (float) (amount * owned.summon().sharedDamage());
        damage.setAmount(amount - passed);
        com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems.executeDamage(
                body, commands, new Damage(damage.getSource(), damage.getDamageCauseIndex(), passed));
    }

    public DamageEventSystem assist() {
        return new Assist();
    }

    private final class Assist extends DamageEventSystem {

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
            if (out.isEmpty()) {
                return;
            }
            Ref<EntityStore> target = chunk.getReferenceTo(index);
            if (target == null) {
                return;
            }
            share(target, store, commands, damage);
            if (!assisting || !(damage.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> attacker = source.getRef();
            if (attacker == null || !attacker.isValid() || attacker.equals(target)) {
                return;
            }
            PlayerRef player = store.getComponent(attacker, PlayerRef.getComponentType());
            PlayerRef hurt = chunk.getComponent(index, PlayerRef.getComponentType());
            try {
                // What the owner hits, their summons hit.
                List<Out> mine =
                        player == null || passive.contains(player.getUuid()) ? null : out.get(player.getUuid());
                if (mine != null) {
                    for (Out summon : mine) {
                        if (summon.entity().isValid() && !summon.entity().equals(target)) {
                            MarkedEntitySupport.get(summon.entity(), store).setMarkedEntity(TARGET_SLOT, target);
                        }
                    }
                }
                // Whoever hits the owner, their summons hit; never each other, and never their owner's own.
                List<Out> guards = hurt == null || passive.contains(hurt.getUuid()) ? null : out.get(hurt.getUuid());
                Owned ofAttacker = owners.get(attacker);
                if (guards != null && (ofAttacker == null || !ofAttacker.owner().equals(hurt.getUuid()))) {
                    for (Out summon : guards) {
                        if (summon.entity().isValid() && !summon.entity().equals(attacker)) {
                            MarkedEntitySupport.get(summon.entity(), store).setMarkedEntity(TARGET_SLOT, attacker);
                        }
                    }
                }
            } catch (RuntimeException e) {
                // Would fail on every hit: stop steering summons instead of flooding the log.
                assisting = false;
                errors.accept("Summons will not be pointed at targets: the game refused it", e);
            }
        }
    }
}
