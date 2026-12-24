package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.google.gson.JsonElement;
import com.hypixel.hytale.builtin.encountermanager.EncounterManager;
import com.hypixel.hytale.builtin.encountermanager.EncounterManagerPlugin;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.nameplate.Nameplate;
import com.hypixel.hytale.server.core.modules.entity.component.HiddenFromAdventurePlayers;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.PersistentModel;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.asset.builder.Builder;
import com.hypixel.hytale.server.npc.asset.builder.BuilderDescriptorState;
import com.hypixel.hytale.server.npc.asset.builder.BuilderSupport;
import com.hypixel.hytale.server.npc.asset.builder.InstructionType;
import com.hypixel.hytale.server.npc.asset.builder.validators.StringNotEmptyValidator;
import com.hypixel.hytale.server.npc.corecomponents.ActionBase;
import com.hypixel.hytale.server.npc.corecomponents.builders.BuilderActionBase;
import com.hypixel.hytale.server.npc.instructions.Action;
import com.hypixel.hytale.server.npc.instructions.ExecutionSupport;
import com.hypixel.hytale.server.npc.sensorinfo.InfoProvider;
import com.hypixel.hytale.server.spawning.SpawnLineage;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.creature.EncounterService;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.EncounterWorld;
import net.ofatech.helixcore.infrastructure.persistence.EncounterCast;
import org.joml.Vector3d;

/** Everything HelixCore touches of Hytale's encounters: which run, who fights in them, and the reward action. */
public final class HytaleEncounters implements EncounterWorld {

    private final EncounterService encounters;
    private final BiConsumer<String, Throwable> errors;
    private volatile Set<String> cast = Set.of();

    public HytaleEncounters(EncounterService encounters, BiConsumer<String, Throwable> errors) {
        this.encounters = encounters;
        this.errors = errors;
    }

    /** Teaches encounter files the action HelixReward; call it in setup, before Hytale reads them. */
    public void registerAction() {
        NPCPlugin.get().<Action>registerCoreComponentType("HelixReward", RewardBuilder::new);
    }

    /**
     * @return the system that follows encounters starting, loading and leaving; register it once
     */
    public RefSystem<EntityStore> tracker() {
        return new Tracker();
    }

    /**
     * @return the system that hears players and an encounter's creatures hurting each other; register it once
     */
    public DamageEventSystem fights() {
        return new Fights();
    }

    @Override
    public List<String> installed() {
        return NPCPlugin.get().getBuilderManager().getAllBuilders().values().stream()
                .filter(info -> info.getBuilder().category() == EncounterManager.class
                        && info.getBuilder().isSpawnable())
                .map(info -> info.getKeyName())
                .toList();
    }

    /** Reads which creatures the installed encounters name; call it whenever Hytale has read its NPC files. */
    public void readCast() {
        Set<String> names = new HashSet<>();
        for (var info : NPCPlugin.get().getBuilderManager().getAllBuilders().values()) {
            if (info.getBuilder().category() != EncounterManager.class || info.getPath() == null) {
                continue;
            }
            try {
                names.addAll(EncounterCast.named(Files.readString(info.getPath())));
            } catch (IOException | RuntimeException e) {
                errors.accept("Could not read which creatures the encounter " + info.getKeyName() + " uses", e);
            }
        }
        cast = Set.copyOf(names);
    }

    /**
     * @return whether an installed encounter names this NPC role
     */
    public boolean casts(String role) {
        return cast.contains(role);
    }

    // The same parts as Hytale's own command /encounter add.
    @Override
    public CompletableFuture<Optional<UUID>> start(String encounter, Home.Spot at) {
        return ask(
                at.world(),
                world -> {
                    var holder = EntityStore.REGISTRY.newHolder();
                    UUID run = UUID.randomUUID();
                    TransformComponent place = new TransformComponent();
                    place.setPosition(new Vector3d(at.x(), at.y(), at.z()));
                    var model = EncounterManagerPlugin.get().getMarkerModel();
                    holder.addComponent(
                            EncounterManager.getComponentType(),
                            new EncounterManager(encounter, NPCPlugin.get().getIndex(encounter)));
                    holder.addComponent(TransformComponent.getComponentType(), place);
                    holder.addComponent(Nameplate.getComponentType(), new Nameplate(encounter));
                    holder.addComponent(UUIDComponent.getComponentType(), new UUIDComponent(run));
                    holder.ensureComponent(HiddenFromAdventurePlayers.getComponentType());
                    holder.addComponent(ModelComponent.getComponentType(), new ModelComponent(model));
                    holder.addComponent(PersistentModel.getComponentType(), new PersistentModel(model.toReference()));
                    Ref<EntityStore> added = world.getEntityStore().getStore().addEntity(holder, AddReason.SPAWN);
                    return added == null || !added.isValid() ? Optional.<UUID>empty() : Optional.of(run);
                },
                Optional.empty());
    }

    @Override
    public CompletableFuture<Boolean> stop(UUID run, String worldName) {
        return ask(
                worldName,
                world -> {
                    Ref<EntityStore> entity = world.getEntityStore().getRefFromUUID(run);
                    if (entity == null || !entity.isValid()) {
                        return false;
                    }
                    Store<EntityStore> store = world.getEntityStore().getStore();
                    SpawnLineage lineage = store.getComponent(entity, SpawnLineage.getComponentType());
                    store.removeEntity(entity, RemoveReason.REMOVE);
                    if (lineage != null && lineage.getLineageId() != null) {
                        removeSpawned(store, lineage.getLineageId());
                    }
                    return true;
                },
                false);
    }

    // Hytale does this itself only for encounters whose file sets CleanupOnRemove.
    private static void removeSpawned(Store<EntityStore> store, String lineage) {
        List<Ref<EntityStore>> spawned = new ArrayList<>();
        BiConsumer<ArchetypeChunk<EntityStore>, CommandBuffer<EntityStore>> collect = (chunk, commands) -> {
            for (int index = 0; index < chunk.size(); index++) {
                SpawnLineage own = chunk.getComponent(index, SpawnLineage.getComponentType());
                if (own != null
                        && lineage.equals(own.getLineageId())
                        && chunk.getComponent(index, PlayerRef.getComponentType()) == null) {
                    spawned.add(chunk.getReferenceTo(index));
                }
            }
        };
        store.forEachChunk(SpawnLineage.getComponentType(), collect);
        for (Ref<EntityStore> creature : spawned) {
            if (creature.isValid()) {
                store.removeEntity(creature, RemoveReason.REMOVE);
            }
        }
    }

    // Hub clicks come on the thread of the player's own world, so waiting here would hold up everyone in it.
    private <T> CompletableFuture<T> ask(String worldName, Function<World, T> work, T absent) {
        World world = Universe.get().getWorld(worldName);
        if (world == null || !world.isAlive()) {
            return CompletableFuture.completedFuture(absent);
        }
        CompletableFuture<T> answer;
        try {
            answer = world.isInThread()
                    ? CompletableFuture.completedFuture(work.apply(world))
                    : CompletableFuture.supplyAsync(() -> work.apply(world), world);
        } catch (RuntimeException e) {
            answer = CompletableFuture.failedFuture(e);
        }
        return answer.exceptionally(e -> {
            errors.accept("Could not start or stop an encounter in " + worldName, e);
            return absent;
        });
    }

    private final class Tracker extends RefSystem<EntityStore> {

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return EncounterManager.getComponentType();
        }

        @Override
        public void onEntityAdded(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull AddReason reason,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            EncounterManager encounter = commands.getComponent(ref, EncounterManager.getComponentType());
            UUIDComponent id = commands.getComponent(ref, UUIDComponent.getComponentType());
            SpawnLineage lineage = commands.getComponent(ref, SpawnLineage.getComponentType());
            TransformComponent place = commands.getComponent(ref, TransformComponent.getComponentType());
            // Hytale gives no lineage to an encounter whose file it could not build.
            if (encounter != null
                    && encounter.getEncounterId() != null
                    && id != null
                    && place != null
                    && lineage != null
                    && lineage.getLineageId() != null) {
                var at = place.getPosition();
                String world = store.getExternalData().getWorld().getName();
                encounters.began(
                        id.getUuid(),
                        encounter.getEncounterId(),
                        lineage.getLineageId(),
                        new Home.Spot(world, at.x, at.y, at.z));
            }
        }

        @Override
        public void onEntityRemove(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull RemoveReason reason,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            if (id != null) {
                encounters.ended(id.getUuid());
            }
        }
    }

    private final class Fights extends DamageEventSystem {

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
            if (damage.isCancelled()
                    || damage.getAmount() <= 0
                    || !(damage.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> attacker = source.getRef();
            if (attacker == null || !attacker.isValid()) {
                return;
            }
            PlayerRef victim = chunk.getComponent(index, PlayerRef.getComponentType());
            PlayerRef hitter = store.getComponent(attacker, PlayerRef.getComponentType());
            if ((victim == null) == (hitter == null)) {
                return;
            }
            SpawnLineage lineage = victim == null
                    ? chunk.getComponent(index, SpawnLineage.getComponentType())
                    : store.getComponent(attacker, SpawnLineage.getComponentType());
            if (lineage != null && lineage.getLineageId() != null) {
                UUID player = (victim == null ? hitter : victim).getUuid();
                encounters.fought(lineage.getLineageId(), PlayerId.of(player));
            }
        }
    }

    private final class RewardBuilder extends BuilderActionBase {

        private String reward = "";

        @Nonnull
        @Override
        public String getShortDescription() {
            return "Pay a HelixCore reward to every player who fought in the encounter";
        }

        @Nonnull
        @Override
        public String getLongDescription() {
            return getShortDescription();
        }

        @Nonnull
        @Override
        public BuilderDescriptorState getBuilderDescriptorState() {
            return BuilderDescriptorState.Stable;
        }

        @Nonnull
        @Override
        public Builder<Action> readConfig(@Nonnull JsonElement data) {
            requireString(
                    data,
                    "Reward",
                    name -> reward = name,
                    StringNotEmptyValidator.get(),
                    BuilderDescriptorState.Stable,
                    "The name of the HelixCore reward",
                    null);
            requireInstructionType(EnumSet.of(InstructionType.Encounter));
            return this;
        }

        @Nonnull
        @Override
        public Action build(@Nonnull BuilderSupport support) {
            return new Reward(this, reward);
        }
    }

    private final class Reward extends ActionBase {

        private final String reward;

        Reward(BuilderActionBase builder, String reward) {
            super(builder);
            this.reward = reward;
        }

        @Override
        public boolean execute(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull ExecutionSupport support,
                @Nullable InfoProvider sensorInfo,
                double dt,
                @Nonnull Store<EntityStore> store) {
            super.execute(ref, support, sensorInfo, dt, store);
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            if (id != null) {
                try {
                    encounters.pay(id.getUuid(), reward);
                } catch (RuntimeException e) {
                    errors.accept("Could not pay the encounter reward " + reward, e);
                }
            }
            return true;
        }
    }
}
