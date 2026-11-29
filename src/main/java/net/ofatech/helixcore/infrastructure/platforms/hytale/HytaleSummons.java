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
import com.hypixel.hytale.server.npc.entities.NPCEntity;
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

    private record Out(String summonId, Ref<EntityStore> entity) {}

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
                        out.computeIfAbsent(owner.value(), id -> new CopyOnWriteArrayList<>())
                                .add(new Out(summonId, spawned.first()));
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
        mine.removeIf(summon -> !summon.entity().isValid());
        return (int) mine.stream()
                .filter(summon -> summon.summonId().equals(summonId))
                .count();
    }

    @Override
    public void dismiss(PlayerId owner) {
        List<Out> mine = out.remove(owner.value());
        if (mine == null) {
            return;
        }
        for (Out summon : mine) {
            Ref<EntityStore> entity = summon.entity();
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
            void killed(UUID killer, @Nullable UUID victim, String what);
        }

        private final Listener listener;

        private final java.util.function.Consumer<UUID> deaths;

        /**
         * @param listener hears kills made by players
         * @param deaths hears every player who died, whatever killed them
         */
        public Kills(Listener listener, java.util.function.Consumer<UUID> deaths) {
            this.listener = listener;
            this.deaths = deaths;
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
            PlayerRef dead = store.getComponent(ref, PlayerRef.getComponentType());
            if (dead != null) {
                deaths.accept(dead.getUuid());
            }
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
            NPCEntity npc = store.getComponent(ref, NPCEntity.getComponentType());
            com.hypixel.hytale.server.core.entity.UUIDComponent id =
                    store.getComponent(ref, com.hypixel.hytale.server.core.entity.UUIDComponent.getComponentType());
            String what = npc != null && npc.getNPCTypeId() != null
                    ? npc.getNPCTypeId()
                    : store.getComponent(ref, PlayerRef.getComponentType()) != null ? "player" : "";
            listener.killed(player.getUuid(), id == null ? null : id.getUuid(), what);
        }
    }

    /**
     * @return the system that points a player's summons at whatever the player hits; register it once
     */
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
            if (!assisting || out.isEmpty() || !(damage.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> attacker = source.getRef();
            PlayerRef player = attacker == null || !attacker.isValid()
                    ? null
                    : store.getComponent(attacker, PlayerRef.getComponentType());
            List<Out> mine = player == null ? null : out.get(player.getUuid());
            Ref<EntityStore> target = chunk.getReferenceTo(index);
            if (mine == null || target == null) {
                return;
            }
            try {
                for (Out summon : mine) {
                    if (summon.entity().isValid() && !summon.entity().equals(target)) {
                        MarkedEntitySupport.get(summon.entity(), store).setMarkedEntity(TARGET_SLOT, target);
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
