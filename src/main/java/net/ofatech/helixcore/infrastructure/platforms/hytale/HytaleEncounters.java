package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.google.gson.JsonElement;
import com.hypixel.hytale.builtin.encountermanager.EncounterManager;
import com.hypixel.hytale.builtin.encountermanager.EncounterManagerPlugin;
import com.hypixel.hytale.builtin.encountermanager.EncounterMembers;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefChangeSystem;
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
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.corecomponents.ActionBase;
import com.hypixel.hytale.server.npc.corecomponents.builders.BuilderActionBase;
import com.hypixel.hytale.server.npc.instructions.Action;
import com.hypixel.hytale.server.npc.instructions.ExecutionSupport;
import com.hypixel.hytale.server.npc.role.support.StateSupport;
import com.hypixel.hytale.server.npc.sensorinfo.InfoProvider;
import com.hypixel.hytale.server.spawning.SpawnLineage;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.creature.EncounterService;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.EncounterWorld;
import net.ofatech.helixcore.infrastructure.persistence.EncounterCast;
import org.joml.Vector3d;

/** Everything HelixCore touches of Hytale's encounters: which run, who fights in them, and the reward action. */
public final class HytaleEncounters implements EncounterWorld {

    private final EncounterService encounters;
    private final BiConsumer<String, Throwable> errors;
    private volatile Set<String> cast = Set.of();
    private ComponentType<EntityStore, Players> players;
    private Predicate<UUID> creature = id -> false;
    private BiConsumer<UUID, List<Contribution>> apply = (id, gives) -> {};

    // Whom a creature that is not a player strikes for, or null.
    private final java.util.function.BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> owner;

    public HytaleEncounters(
            EncounterService encounters,
            java.util.function.BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> owner,
            BiConsumer<String, Throwable> errors) {
        this.encounters = encounters;
        this.owner = owner;
        this.errors = errors;
    }

    /** Teaches encounter files HelixCore's actions; call it in setup, before Hytale reads them. */
    public void registerActions() {
        register("HelixReward", "Pay a HelixCore reward to every player who fought", "Reward", encounters::pay);
        register("HelixBeaten", "Tell HelixCore the fight was won", null, (run, none) -> encounters.beaten(run));
        register("HelixPhase", "Tell HelixCore the fight reached a phase", "Phase", encounters::phase);
    }

    private void register(String type, String description, @Nullable String field, BiConsumer<UUID, String> run) {
        NPCPlugin.get().<Action>registerCoreComponentType(type, () -> new ActionBuilder(type, description, field, run));
    }

    /**
     * Makes creatures of an encounter grow with its players.
     *
     * @param registry where the count is saved on the creature, so it is the same after a reload
     * @param creature whether an entity id is a HelixCore creature in the world
     * @param apply gives a creature what it has on top
     * @return the system that hears a spawned creature being tied to its encounter; register it once
     */
    public RefChangeSystem<EntityStore, SpawnLineage> scaling(
            ComponentRegistryProxy<EntityStore> registry,
            Predicate<UUID> creature,
            BiConsumer<UUID, List<Contribution>> apply) {
        players = registry.registerComponent(Players.class, "HelixCore_EncounterPlayers", Players.CODEC);
        this.creature = creature;
        this.apply = apply;
        return new Spawned();
    }

    /** Grows a creature, by the count saved on it if it has one; on its world's thread, after it is known. */
    public void grow(UUID id, Ref<EntityStore> ref, CommandBuffer<EntityStore> commands) {
        if (!creature.test(id)) {
            return;
        }
        Players saved = commands.getComponent(ref, players);
        if (saved == null) {
            SpawnLineage lineage = commands.getComponent(ref, SpawnLineage.getComponentType());
            if (lineage == null || lineage.getLineageId() == null) {
                return;
            }
            var growth = encounters.growth(lineage.getLineageId(), run -> members(run, commands));
            if (growth.isEmpty()) {
                return;
            }
            saved = new Players(growth.get().encounter(), growth.get().extra());
            commands.putComponent(ref, players, saved);
        }
        apply.accept(id, encounters.scaling(saved.encounter, saved.extra));
    }

    // The players around the fight, as its file's sensor collects them; scaling counts the same ones.
    private static List<UUID> around(UUID run, CommandBuffer<EntityStore> commands) {
        EncounterMembers members = collected(run, commands);
        return members == null
                ? List.of()
                : members.getMemberTtl().keySet().stream()
                        .filter(Ref::isValid)
                        .map(member -> commands.getComponent(member, PlayerRef.getComponentType()))
                        .filter(Objects::nonNull)
                        .map(PlayerRef::getUuid)
                        .toList();
    }

    private static int members(UUID run, CommandBuffer<EntityStore> commands) {
        EncounterMembers members = collected(run, commands);
        return members == null ? 0 : members.getMemberTtl().size();
    }

    private static EncounterMembers collected(UUID run, CommandBuffer<EntityStore> commands) {
        Ref<EntityStore> encounter = commands.getStore()
                .getExternalData()
                .getWorld()
                .getEntityStore()
                .getRefFromUUID(run);
        return encounter == null || !encounter.isValid()
                ? null
                : commands.getComponent(encounter, EncounterMembers.getComponentType());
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

    // Looked up first: Hytale warns about a state the file does not have, and throws for a file with none.
    @Override
    public CompletableFuture<Boolean> phase(UUID run, String worldName, String state) {
        return ask(
                worldName,
                world -> {
                    Ref<EntityStore> entity = world.getEntityStore().getRefFromUUID(run);
                    if (entity == null || !entity.isValid()) {
                        return false;
                    }
                    Store<EntityStore> store = world.getEntityStore().getStore();
                    StateSupport states = store.getComponent(entity, StateSupport.getComponentType());
                    int index;
                    try {
                        index = states == null ? -1 : states.getStateHelper().getStateIndex(state);
                    } catch (NullPointerException e) {
                        return false;
                    }
                    if (index < 0) {
                        return false;
                    }
                    states.setState(entity, state, null, store);
                    return states.getStateIndex() == index;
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
            errors.accept("Could not reach an encounter in " + worldName, e);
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
            if (victim != null && hitter != null) {
                return;
            }
            if (victim == null && hitter == null) {
                SpawnLineage struck = chunk.getComponent(index, SpawnLineage.getComponentType());
                UUID master = struck == null || struck.getLineageId() == null ? null : owner.apply(attacker, store);
                if (master != null) {
                    encounters.foughtThrough(struck.getLineageId(), PlayerId.of(master), run -> around(run, commands));
                }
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

    private static final class Players implements Component<EntityStore> {

        static final BuilderCodec<Players> CODEC = BuilderCodec.builder(Players.class, Players::new)
                .append(
                        new KeyedCodec<>("Encounter", Codec.STRING),
                        (saved, name) -> saved.encounter = name == null ? "" : name,
                        saved -> saved.encounter)
                .add()
                .append(
                        new KeyedCodec<>("Extra", Codec.INTEGER),
                        (saved, extra) -> saved.extra = extra == null ? 0 : extra,
                        saved -> saved.extra)
                .add()
                .build();

        private String encounter = "";
        private int extra;

        Players() {}

        Players(String encounter, int extra) {
            this.encounter = encounter;
            this.extra = extra;
        }

        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public Component<EntityStore> clone() {
            return new Players(encounter, extra);
        }
    }

    // Hytale adds a spawned creature first and ties it to its encounter just after.
    private final class Spawned extends RefChangeSystem<EntityStore, SpawnLineage> {

        @Nonnull
        @Override
        public ComponentType<EntityStore, SpawnLineage> componentType() {
            return SpawnLineage.getComponentType();
        }

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return NPCComponent.getComponentType();
        }

        @Override
        public void onComponentAdded(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull SpawnLineage lineage,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            UUIDComponent id = commands.getComponent(ref, UUIDComponent.getComponentType());
            if (id != null) {
                grow(id.getUuid(), ref, commands);
            }
        }

        @Override
        public void onComponentSet(
                @Nonnull Ref<EntityStore> ref,
                SpawnLineage before,
                @Nonnull SpawnLineage lineage,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {}

        @Override
        public void onComponentRemoved(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull SpawnLineage lineage,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {}
    }

    private final class ActionBuilder extends BuilderActionBase {

        private final String type;
        private final String description;
        private final String field;
        private final BiConsumer<UUID, String> run;
        private String value = "";

        ActionBuilder(String type, String description, @Nullable String field, BiConsumer<UUID, String> run) {
            this.type = type;
            this.description = description;
            this.field = field;
            this.run = run;
        }

        @Nonnull
        @Override
        public String getShortDescription() {
            return description;
        }

        @Nonnull
        @Override
        public String getLongDescription() {
            return description;
        }

        @Nonnull
        @Override
        public BuilderDescriptorState getBuilderDescriptorState() {
            return BuilderDescriptorState.Stable;
        }

        @Nonnull
        @Override
        public Builder<Action> readConfig(@Nonnull JsonElement data) {
            if (field != null) {
                requireString(
                        data,
                        field,
                        text -> value = text,
                        StringNotEmptyValidator.get(),
                        BuilderDescriptorState.Stable,
                        "The name HelixCore is told",
                        null);
            }
            requireInstructionType(EnumSet.of(InstructionType.Encounter));
            return this;
        }

        @Nonnull
        @Override
        public Action build(@Nonnull BuilderSupport support) {
            return new Told(this, type, value, run);
        }
    }

    private final class Told extends ActionBase {

        private final String type;
        private final String value;
        private final BiConsumer<UUID, String> run;

        Told(BuilderActionBase builder, String type, String value, BiConsumer<UUID, String> run) {
            super(builder);
            this.type = type;
            this.value = value;
            this.run = run;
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
                    run.accept(id.getUuid(), value);
                } catch (RuntimeException e) {
                    errors.accept("The encounter action " + type + " " + value + " failed", e);
                }
            }
            return true;
        }
    }
}
