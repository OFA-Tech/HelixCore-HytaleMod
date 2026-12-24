package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.google.gson.JsonElement;
import com.hypixel.hytale.builtin.encountermanager.EncounterManager;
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
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.universe.PlayerRef;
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
import java.util.EnumSet;
import java.util.UUID;
import java.util.function.BiConsumer;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.creature.EncounterService;

/** Everything HelixCore touches of Hytale's encounters: which run, who fights in them, and the reward action. */
public final class HytaleEncounters {

    private final EncounterService encounters;
    private final BiConsumer<String, Throwable> errors;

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
            // Hytale gives no lineage to an encounter whose file it could not build.
            if (encounter != null
                    && encounter.getEncounterId() != null
                    && id != null
                    && lineage != null
                    && lineage.getLineageId() != null) {
                encounters.began(id.getUuid(), encounter.getEncounterId(), lineage.getLineageId());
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
