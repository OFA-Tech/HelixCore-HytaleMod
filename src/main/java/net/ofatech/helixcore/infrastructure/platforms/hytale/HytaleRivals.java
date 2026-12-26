package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.builtin.instances.config.InstanceWorldConfig;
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
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.dependency.SystemGroupDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.ISystem;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.component.system.StoreSystem;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.server.core.asset.type.attitude.Attitude;
import com.hypixel.hytale.server.core.asset.type.gameplay.DeathConfig;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathSystems;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatValue;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.blackboard.Blackboard;
import com.hypixel.hytale.server.npc.blackboard.view.attitude.AttitudeView;
import com.hypixel.hytale.server.npc.blackboard.view.attitude.IAttitudeProvider;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.role.support.DisplayNameSupport;
import com.hypixel.hytale.server.npc.role.support.MarkedEntitySupport;
import com.hypixel.hytale.server.npc.role.support.StateSupport;
import com.hypixel.hytale.server.spawning.ISpawnableWithModel;
import com.hypixel.hytale.server.spawning.SpawnLineage;
import com.hypixel.hytale.server.spawning.SpawnTestResult;
import com.hypixel.hytale.server.spawning.SpawningContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.api.ClaimsApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.AreasApi;
import net.ofatech.helixcore.application.creature.HunterVisits;
import net.ofatech.helixcore.application.rival.RivalService;
import net.ofatech.helixcore.application.summon.Strikes;
import net.ofatech.helixcore.domain.model.rival.Killer;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.RivalBody;
import net.ofatech.helixcore.domain.ports.RivalWorld;
import org.joml.Vector3d;

/** Everything HelixCore's rivals touch of Hytale. */
public final class HytaleRivals implements RivalWorld {

    private final ComponentType<EntityStore, Mark> type;
    private final Map<UUID, Ref<EntityStore>> bodies = new ConcurrentHashMap<>();
    private final RivalService rivals;
    private final Predicate<String> cast;
    private final ClaimsApi claims;
    private final Function<PlayerId, OptionalInt> levels;
    private final Function<UUID, Ref<EntityStore>> creatures;
    private final BiConsumer<String, Throwable> errors;

    // Whom a creature that is not a player strikes for, or null.
    private final java.util.function.BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> owner;
    private final ComponentType<EntityStore, HytaleSummons.Mark> summoned;
    private final HunterVisits hunters;
    private final BiPredicate<PlayerId, UUID> hunterRewards;
    private final Predicate<UUID> frozen;

    /**
     * @param levels the level of a creature; empty for an NPC HelixCore does not follow
     * @param creatures the entity of a creature; null for one that is not loaded
     * @param cast whether an installed encounter names a role
     */
    public HytaleRivals(
            ComponentRegistryProxy<EntityStore> registry,
            RivalService rivals,
            Function<PlayerId, OptionalInt> levels,
            Function<UUID, Ref<EntityStore>> creatures,
            Predicate<String> cast,
            java.util.function.BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> owner,
            HytaleSummons summonWorld,
            ClaimsApi claims,
            HunterVisits hunters,
            BiPredicate<PlayerId, UUID> hunterRewards,
            Predicate<UUID> frozen,
            BiConsumer<String, Throwable> errors) {
        summoned = summonWorld.mark();
        this.owner = owner;
        type = registry.registerComponent(Mark.class, "HelixCore_Rival", Mark.CODEC);
        this.rivals = rivals;
        this.levels = levels;
        this.creatures = creatures;
        this.cast = cast;
        this.claims = claims;
        this.hunters = hunters;
        this.hunterRewards = hunterRewards;
        this.frozen = frozen;
        this.errors = errors;
    }

    /**
     * @return the systems that follow rivals and their fights; register each once
     */
    public List<ISystem<EntityStore>> systems() {
        return List.of(new Deaths(), new Tracker(), new Blows(), new Attitudes(), new HunterDrops());
    }

    @Override
    public boolean reachable(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> RivalBody.reachable(
                        store.getComponent(entity, DeathComponent.getComponentType()) != null, instance(world)),
                false);
    }

    @Override
    public boolean sheltered(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    TransformComponent at = store.getComponent(entity, TransformComponent.getComponentType());
                    return at != null
                            && sheltered(
                                    player,
                                    world,
                                    at.getPosition().x(),
                                    at.getPosition().z());
                },
                false);
    }

    private boolean sheltered(PlayerId player, World world, double x, double z) {
        return RivalBody.sheltered(
                claims.problem().equals(Optional.of(ClaimsApi.Problem.NOTHING_READABLE)),
                claims.at(world.getName(), (int) Math.floor(x), (int) Math.floor(z)),
                player);
    }

    private static boolean instance(World world) {
        return InstanceWorldConfig.get(world.getWorldConfig()) != null;
    }

    @Override
    public boolean appear(Rival rival, UUID body, String name, Map<String, String> look) {
        return appear(rival.player(), rival.role(), body, new Mark(rival.id().toString()), name, look);
    }

    /** Runs on the player's world thread. Existing visits are checked even between rolls. */
    public void hunt(
            PlayerId player,
            AreasApi areas,
            ToIntFunction<PlayerId> level,
            Predicate<String> known,
            boolean roll,
            Instant now) {
        HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    String where = world.getName();
                    var area = areas.area(where);
                    List<String> roles = area.isPresent() ? areas.hunterRoles(where) : List.of();
                    boolean reachable = RivalBody.reachable(
                            store.getComponent(entity, DeathComponent.getComponentType()) != null, instance(world));
                    boolean sheltered = sheltered(player, entity, store);
                    boolean held = frozen.test(player.value());
                    hunters.retire(player, where, reachable, sheltered, held, now)
                            .ifPresent(this::remove);
                    if (roll && !roles.isEmpty()) {
                        hunters.start(
                                        player,
                                        where,
                                        level.applyAsInt(player),
                                        area.orElseThrow().highest(),
                                        areas.hunterLevelMargin().get(),
                                        areas.hunterCooldownMinutes().get(),
                                        roles,
                                        known,
                                        reachable,
                                        sheltered,
                                        held,
                                        ThreadLocalRandom.current().nextDouble(),
                                        now)
                                .ifPresent(visit -> {
                                    boolean appeared = false;
                                    try {
                                        appeared = hunters.hunts(visit.body(), player.value())
                                                && appear(
                                                        player,
                                                        visit.role(),
                                                        visit.body(),
                                                        new Mark(Mark.HUNTER),
                                                        null,
                                                        Map.of());
                                    } finally {
                                        if (!appeared) {
                                            if (bodies.containsKey(visit.body())) {
                                                hunterLeft(player);
                                            } else {
                                                hunters.removed(visit.body());
                                            }
                                        }
                                    }
                                });
                    }
                    return null;
                },
                null);
    }

    /** Ends the player's hunt; its body is removed on its own world thread. */
    public void hunterLeft(PlayerId player) {
        hunters.leave(player).ifPresent(this::remove);
    }

    private boolean sheltered(PlayerId player, Ref<EntityStore> entity, Store<EntityStore> store) {
        TransformComponent at = store.getComponent(entity, TransformComponent.getComponentType());
        return at == null
                || sheltered(
                        player,
                        store.getExternalData().getWorld(),
                        at.getPosition().x(),
                        at.getPosition().z());
    }

    private boolean appear(
            PlayerId pursued, String roleName, UUID body, Mark mark, String name, Map<String, String> look) {
        return HytalePlayers.ask(
                pursued,
                (playerRef, entity, store, world) -> {
                    if (mark.hunter()
                            && (frozen.test(pursued.value())
                                    || sheltered(pursued, entity, store)
                                    || !hunters.hunts(body, pursued.value())
                                    || hunters.visit(body)
                                            .filter(visit -> visit.world().equals(world.getName()))
                                            .isEmpty())) {
                        return false;
                    }
                    int role = NPCPlugin.get().getIndex(roleName);
                    var builder = role < 0 ? null : NPCPlugin.get().tryGetCachedValidRole(role);
                    TransformComponent at = store.getComponent(entity, TransformComponent.getComponentType());
                    if (at == null || !(builder instanceof ISpawnableWithModel kind) || !builder.isSpawnable()) {
                        return false;
                    }
                    SpawningContext spot = new SpawningContext();
                    try {
                        if (!spot.setSpawnable(kind)) {
                            return false;
                        }
                        Vector3d player = new Vector3d(at.getPosition());
                        return RivalBody.appear(player.x, player.z, ThreadLocalRandom.current()::nextDouble, (x, z) -> {
                            if (sheltered(pursued, world, x, z)
                                    || !spot.set(world, x, player.y, z)
                                    || spot.canSpawn() != SpawnTestResult.TEST_OK
                                    || spot.getModel() == null
                                    || mark.hunter() && sheltered(pursued, world, spot.xSpawn, spot.zSpawn)) {
                                return false;
                            }
                            return NPCPlugin.get()
                                            .spawnEntity(
                                                    store,
                                                    role,
                                                    new Vector3d(spot.xSpawn, spot.ySpawn, spot.zSpawn),
                                                    new Rotation3f(),
                                                    scarred(spot.getModel(), look),
                                                    (npc, holder, into) -> {
                                                        holder.putComponent(
                                                                UUIDComponent.getComponentType(),
                                                                new UUIDComponent(body));
                                                        holder.putComponent(type, mark);
                                                        if (mark.hunter()) {
                                                            holder.ensureComponent(store.getRegistry()
                                                                    .getNonSerializedComponentType());
                                                        }
                                                        if (name != null) {
                                                            DisplayNameSupport.setDisplayName(holder, name);
                                                        }
                                                    },
                                                    (npc, ref, into) -> goFor(ref, entity, into))
                                    != null;
                        });
                    } finally {
                        spot.releaseFull();
                    }
                },
                false);
    }

    // Hytale's own idle state never looks at a target it was handed, so the state changes too.
    private static void goFor(Ref<EntityStore> rival, Ref<EntityStore> player, Store<EntityStore> store) {
        MarkedEntitySupport.get(rival, store).setMarkedEntity(HytaleSummons.TARGET_SLOT, player);
        StateSupport states = store.getComponent(rival, StateSupport.getComponentType());
        if (states == null) {
            return;
        }
        RivalBody.chase(state -> {
                    try {
                        return states.getStateHelper().getStateIndex(state) >= 0;
                    } catch (NullPointerException e) {
                        // A role with no states at all.
                        return false;
                    }
                })
                .ifPresent(state -> states.setState(rival, state, null, store));
    }

    /** The same model with other attachments; what the model does not have is left out. */
    private static Model scarred(Model model, Map<String, String> look) {
        ModelAsset asset = look.isEmpty() || model.getModelAssetId() == null
                ? null
                : ModelAsset.getAssetMap().getAsset(model.getModelAssetId());
        if (asset == null || asset.getRandomAttachmentSets() == null) {
            return model;
        }
        Map<String, String> shown =
                RivalBody.shown(model.getRandomAttachmentIds(), asset.getRandomAttachmentSets(), look);
        return Model.createScaledModel(
                asset, model.getScale(), shown, model.getConditionalAttachmentIds(), null, false);
    }

    @Override
    public CompletableFuture<Boolean> take(UUID creature, Function<Killer, CompletionStage<Boolean>> becomes) {
        Ref<EntityStore> entity = creatures.apply(creature);
        if (entity == null || !entity.isValid()) {
            return CompletableFuture.completedFuture(false);
        }
        Store<EntityStore> store = entity.getStore();
        try {
            CompletableFuture<CompletionStage<Boolean>> asked = CompletableFuture.supplyAsync(
                    () -> {
                        NPCComponent npc =
                                entity.isValid() ? store.getComponent(entity, NPCComponent.getComponentType()) : null;
                        OptionalInt level = levels.apply(PlayerId.of(creature));
                        if (npc == null
                                || npc.getNPCTypeId() == null
                                || level.isEmpty()
                                || store.getComponent(entity, DeathComponent.getComponentType()) != null) {
                            return CompletableFuture.completedFuture(false);
                        }
                        return becomes.apply(killer(entity, npc, creature, level.getAsInt(), store));
                    },
                    store.getExternalData().getWorld());
            return asked.thenCompose(became -> became).thenApply(became -> {
                if (became) {
                    takeOut(entity, store);
                }
                return became;
            });
        } catch (RuntimeException e) {
            // Its world is closing.
            return CompletableFuture.completedFuture(false);
        }
    }

    // Its rival is on disk by now; one that died meanwhile is left to its death.
    private void takeOut(Ref<EntityStore> entity, Store<EntityStore> store) {
        try {
            store.getExternalData().getWorld().execute(() -> {
                if (entity.isValid() && store.getComponent(entity, DeathComponent.getComponentType()) == null) {
                    store.removeEntity(entity, RemoveReason.REMOVE);
                }
            });
        } catch (RuntimeException e) {
            errors.accept("Could not take what became a rival out of the world", e);
        }
    }

    /**
     * @return whether a role looks like a boss or a tamed animal; only once Hytale has read its NPC files
     */
    public boolean risky(String role) {
        Killer looks =
                Killer.of(new UUID(0, 0), role, 1, file(NPCPlugin.get().getIndex(role)), cast.test(role), false, false);
        return looks.boss() || looks.tamed();
    }

    private static String file(int role) {
        var file = role < 0 ? null : NPCPlugin.get().getRoleBuilderInfo(role);
        return file == null || file.getPath() == null ? "" : file.getPath().toString();
    }

    @Override
    public void remove(UUID body) {
        Ref<EntityStore> entity = bodies.get(body);
        if (entity == null || !entity.isValid()) {
            return;
        }
        Store<EntityStore> store = entity.getStore();
        try {
            // Later, because a store cannot be changed while its systems run, and a blow is heard in one.
            store.getExternalData().getWorld().execute(() -> {
                if (entity.isValid()) {
                    Mark mark = store.getComponent(entity, type);
                    if (mark == null
                            || !mark.hunter()
                            || store.getComponent(entity, DeathComponent.getComponentType()) == null) {
                        store.removeEntity(entity, RemoveReason.REMOVE);
                    }
                }
            });
        } catch (RuntimeException e) {
            // Its world is closing; the body is taken out when that world loads again.
            errors.accept("Could not take a rival out of the world yet", e);
        }
    }

    /** Says on a body which rival it is, so one left from an earlier visit is known when it loads. */
    private static final class Mark implements Component<EntityStore> {

        static final String HUNTER = "hunter";
        static final BuilderCodec<Mark> CODEC = BuilderCodec.builder(Mark.class, Mark::new)
                .append(
                        new KeyedCodec<>("Rival", Codec.STRING),
                        (mark, rival) -> mark.rival = rival == null ? "" : rival,
                        mark -> mark.rival)
                .add()
                .build();

        private String rival = "";

        Mark() {}

        Mark(String rival) {
            this.rival = rival;
        }

        boolean hunter() {
            return HUNTER.equals(rival);
        }

        UUID id() {
            try {
                return UUID.fromString(rival);
            } catch (IllegalArgumentException e) {
                // Damaged: no rival has this id, so the body is taken out.
                return new UUID(0, 0);
            }
        }

        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public Component<EntityStore> clone() {
            return new Mark(rival);
        }
    }

    private final class Tracker extends RefSystem<EntityStore> {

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
            Mark mark = commands.getComponent(ref, type);
            UUIDComponent id = commands.getComponent(ref, UUIDComponent.getComponentType());
            if (mark != null && id != null) {
                UUID body = id.getUuid();
                boolean belongs = mark.hunter()
                        ? hunters.visit(body)
                                .filter(visit ->
                                        hunters.hunts(body, visit.player().value()))
                                .isPresent()
                        : rivals.belongs(mark.id(), body);
                if (belongs && bodies.putIfAbsent(body, ref) == null) {
                    return;
                }
                if (mark.hunter() && !belongs && !bodies.containsKey(body)) {
                    hunters.removed(body);
                }
            }
            commands.tryRemoveEntity(ref, RemoveReason.REMOVE);
        }

        @Override
        public void onEntityRemove(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull RemoveReason reason,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            if (id != null && bodies.remove(id.getUuid(), ref)) {
                Mark mark = store.getComponent(ref, type);
                if (mark != null && mark.hunter()) {
                    hunters.removed(id.getUuid());
                } else if (reason == RemoveReason.REMOVE) {
                    rivals.removed(id.getUuid());
                }
            }
        }
    }

    private final class Blows extends DamageEventSystem {

        // Last before the damage is done, so the blow is as strong as it will really be.
        @Nonnull
        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            DamageModule damage = DamageModule.get();
            if (damage == null || damage.getGatherDamageGroup() == null || damage.getFilterDamageGroup() == null) {
                return Set.of();
            }
            return Set.of(
                    new SystemGroupDependency<>(Order.AFTER, damage.getGatherDamageGroup()),
                    new SystemGroupDependency<>(Order.AFTER, damage.getFilterDamageGroup()),
                    new SystemDependency<>(Order.AFTER, HytaleTraitSystems.Taken.class),
                    new SystemDependency<>(Order.BEFORE, DamageSystems.ApplyDamage.class));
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
            if (!Strikes.counts(damage.isCancelled(), damage.getAmount())) {
                return;
            }
            Ref<EntityStore> from = damage.getSource() instanceof Damage.EntitySource source ? source.getRef() : null;
            boolean known = from != null && from.isValid();
            UUIDComponent id = chunk.getComponent(index, UUIDComponent.getComponentType());
            PlayerRef victim = chunk.getComponent(index, PlayerRef.getComponentType());
            Ref<EntityStore> target = chunk.getReferenceTo(index);
            Mark sourceMark = known ? store.getComponent(from, type) : null;
            if (sourceMark != null
                    && sourceMark.hunter()
                    && !hunterMayStrike(uuid(from, store), from, target, victim, id, store)) {
                damage.setCancelled(true);
                return;
            }
            if (victim != null) {
                UUIDComponent hitter = sourceMark != null && !sourceMark.hunter()
                        ? store.getComponent(from, UUIDComponent.getComponentType())
                        : null;
                if (hitter != null) {
                    // It is sent away within a second; until then its blows do nothing here.
                    if (rivals.isBody(hitter.getUuid()) && sheltered(PlayerId.of(victim.getUuid()))) {
                        damage.setAmount(0);
                        return;
                    }
                    rivals.struck(hitter.getUuid(), PlayerId.of(victim.getUuid()));
                }
                return;
            }
            Mark mark = chunk.getComponent(index, type);
            if (id == null || mark == null) {
                return;
            }
            if (mark.hunter()) {
                UUID attacker = known ? uuid(from, store) : null;
                if (attacker != null && !target.equals(from)) {
                    hunters.struck(id.getUuid(), attacker);
                    store.getExternalData().getWorld().execute(() -> {
                        if (target.isValid() && from.isValid() && hunters.hunts(id.getUuid(), attacker)) {
                            goFor(target, from, store);
                        }
                    });
                }
                return;
            }
            EntityStatValue health =
                    chunk.getComponent(index, EntityStatMap.getComponentType()).get(DefaultEntityStatTypes.getHealth());
            DamageCause cause = DamageCause.getAssetMap().getAsset(damage.getDamageCauseIndex());
            PlayerRef hitter = known ? store.getComponent(from, PlayerRef.getComponentType()) : null;
            boolean deadly = health != null && RivalBody.deadly(health.get(), health.getMin(), damage.getAmount());
            switch (rivals.hurt(
                    id.getUuid(),
                    // A creature's blow is its owner's: they fought, and are paid like anyone who did.
                    Optional.ofNullable(Strikes.answersFor(
                                    hitter == null ? null : hitter.getUuid(),
                                    known ? from : null,
                                    body -> owner.apply(body, store)))
                            .map(PlayerId::of),
                    cause == null || cause.getId() == null ? "" : cause.getId(),
                    damage.getAmount(),
                    deadly)) {
                case LANDS -> {}
                case TURNED -> damage.setAmount(0);
                // From here on it is a creature like any other, and dies like one.
                case LAST -> commands.tryRemoveComponent(chunk.getReferenceTo(index), type);
            }
        }
    }

    private static UUID uuid(Ref<EntityStore> ref, Store<EntityStore> store) {
        UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
        return id == null ? null : id.getUuid();
    }

    private boolean hunterMayStrike(
            UUID hunter,
            Ref<EntityStore> from,
            Ref<EntityStore> target,
            PlayerRef victim,
            UUIDComponent id,
            Store<EntityStore> store) {
        UUID other = victim == null ? id == null ? null : id.getUuid() : victim.getUuid();
        if (other == null || !hunters.hunts(hunter, other)) {
            return false;
        }
        var visit = hunters.visit(hunter).orElse(null);
        if (visit == null) {
            return false;
        }
        PlayerRef pursued = Universe.get().getPlayer(visit.player().value());
        Ref<EntityStore> pursuedBody = pursued == null ? null : pursued.getReference();
        if (pursuedBody == null
                || !pursuedBody.isValid()
                || pursuedBody.getStore() != store
                || store.getComponent(pursuedBody, DeathComponent.getComponentType()) != null) {
            return false;
        }
        return hunters.mayStrike(
                hunter,
                other,
                sheltered(visit.player(), pursuedBody, store)
                        || sheltered(visit.player(), from, store)
                        || sheltered(victim == null ? visit.player() : PlayerId.of(other), target, store),
                frozen.test(visit.player().value()));
    }

    private final class Attitudes extends StoreSystem<EntityStore> {

        // Before creature memory (50 after scripted overrides): a rivalry does not fade as a grudge does.
        private static final int PRIORITY = IAttitudeProvider.OVERRIDE_PRIORITY + 25;

        @Override
        public void onSystemAddedToStore(@Nonnull Store<EntityStore> store) {
            store.getResource(Blackboard.getResourceType())
                    .getView(AttitudeView.class, 0)
                    .registerProvider(PRIORITY, (creature, role, target, accessor) -> {
                        Mark mark = accessor.getComponent(creature, type);
                        if (mark == null) {
                            return null;
                        }
                        PlayerRef player = accessor.getComponent(target, PlayerRef.getComponentType());
                        if (mark.hunter()) {
                            UUIDComponent hunter = accessor.getComponent(creature, UUIDComponent.getComponentType());
                            UUIDComponent other = player == null
                                    ? accessor.getComponent(target, UUIDComponent.getComponentType())
                                    : null;
                            UUID candidate = player == null ? other == null ? null : other.getUuid() : player.getUuid();
                            return hunter != null && candidate != null && hunters.hunts(hunter.getUuid(), candidate)
                                    ? Attitude.HOSTILE
                                    : Attitude.IGNORE;
                        }
                        UUIDComponent id = player == null
                                ? null
                                : accessor.getComponent(creature, UUIDComponent.getComponentType());
                        if (id == null) {
                            return null;
                        }
                        return switch (rivals.stance(id.getUuid(), PlayerId.of(player.getUuid()))) {
                            case HUNTS -> Attitude.HOSTILE;
                            case IGNORES -> Attitude.IGNORE;
                            case USUAL -> null;
                        };
                    });
        }

        @Override
        public void onSystemRemovedFromStore(@Nonnull Store<EntityStore> store) {}
    }

    private final class Deaths extends DeathSystems.OnDeathSystem {

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }

        @Override
        public void onComponentAdded(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull DeathComponent component,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            PlayerRef dead = store.getComponent(ref, PlayerRef.getComponentType());
            if (dead != null) {
                hunterLeft(PlayerId.of(dead.getUuid()));
            }
            Damage death = component.getDeathInfo();
            if (dead == null || death == null || !(death.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> killer = source.getRef();
            // One that died in the same moment stays dead.
            if (killer == null
                    || !killer.isValid()
                    || store.getComponent(killer, DeathComponent.getComponentType()) != null) {
                return;
            }
            NPCComponent npc = store.getComponent(killer, NPCComponent.getComponentType());
            UUIDComponent id = store.getComponent(killer, UUIDComponent.getComponentType());
            OptionalInt level = id == null ? OptionalInt.empty() : levels.apply(PlayerId.of(id.getUuid()));
            if (npc == null || npc.getNPCTypeId() == null || level.isEmpty()) {
                return;
            }
            try {
                rivals.killed(PlayerId.of(dead.getUuid()), killer(killer, npc, id.getUuid(), level.getAsInt(), store))
                        .thenAccept(made -> made.ifPresent(rival -> takeOut(killer, store)));
            } catch (RuntimeException e) {
                errors.accept("Could not make a rival of what killed " + dead.getUsername(), e);
            }
        }
    }

    private final class HunterDrops extends DeathSystems.OnDeathSystem {

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return type;
        }

        @Override
        public void onComponentAdded(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull DeathComponent component,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            Mark mark = store.getComponent(ref, type);
            Damage death = component.getDeathInfo();
            if (mark == null
                    || !mark.hunter()
                    || death == null
                    || !(death.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> from = source.getRef();
            if (from == null || !from.isValid()) {
                return;
            }
            PlayerRef player = store.getComponent(from, PlayerRef.getComponentType());
            UUID killer = player == null ? owner.apply(from, store) : player.getUuid();
            if (killer != null && !hunterRewards.test(PlayerId.of(killer), uuid(ref, store))) {
                component.setItemsLossMode(DeathConfig.ItemsLossMode.NONE);
            }
        }
    }

    private Killer killer(Ref<EntityStore> entity, NPCComponent npc, UUID id, int level, Store<EntityStore> store) {
        // Hytale gives a lineage only to what an encounter spawns; HelixCore gives one to what a player calls.
        // A camp member's mark holds while its record cannot be read, when the service cannot tell.
        HytaleSummons.Mark body = store.getComponent(entity, summoned);
        boolean spawnedFor = RivalBody.spawnedFor(
                body != null && body.member,
                store.getComponent(entity, SpawnLineage.getComponentType()) != null,
                store.getComponent(entity, type) != null);
        return Killer.of(
                id,
                npc.getNPCTypeId(),
                level,
                file(npc.getRoleIndex()),
                cast.test(npc.getNPCTypeId()),
                spawnedFor,
                instance(store.getExternalData().getWorld()));
    }
}
