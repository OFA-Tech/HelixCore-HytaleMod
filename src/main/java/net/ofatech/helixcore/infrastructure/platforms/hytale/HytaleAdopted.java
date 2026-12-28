package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.builtin.mounts.MountPlugin;
import com.hypixel.hytale.builtin.mounts.NPCMountComponent;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.reference.InvalidatablePersistentRef;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathSystems;
import com.hypixel.hytale.server.core.modules.entity.teleport.TeleportRecord;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.modules.time.WorldTimeResource;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.TargetUtil;
import com.hypixel.hytale.server.flock.FlockMembership;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.components.SpawnBeaconReference;
import com.hypixel.hytale.server.npc.components.SpawnMarkerReference;
import com.hypixel.hytale.server.npc.role.support.DisplayNameSupport;
import com.hypixel.hytale.server.npc.role.support.MarkedEntitySupport;
import com.hypixel.hytale.server.spawning.SpawnLineage;
import com.hypixel.hytale.server.spawning.beacons.LegacySpawnBeaconComponent;
import com.hypixel.hytale.server.spawning.spawnmarkers.SpawnMarkerEntity;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.summon.Adoptable;
import net.ofatech.helixcore.application.summon.RideSpeeds;
import net.ofatech.helixcore.application.summon.SummonService;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.ports.WildCreatures;

/**
 * Adopted creatures in the game. Everything here follows from reading the server's code and has not been seen
 * working: that the mark survives unload and restart, and that the creature stops despawning.
 */
public final class HytaleAdopted implements WildCreatures {

    private static final Duration PATIENCE = Duration.ofSeconds(5);
    private static final String LINEAGE = Adoptable.LINEAGE;
    private static final double LOOK = 16;

    // Every loaded creature, as any of them may be adopted.
    private final Map<UUID, Ref<EntityStore>> loaded = new ConcurrentHashMap<>();
    // The mark each adopted body had here: the game hands the same one over when it moves a body to another world.
    private final Map<UUID, Object> tokens = new ConcurrentHashMap<>();

    // Bodies somebody may be riding.
    private final Set<UUID> ridden = ConcurrentHashMap.newKeySet();

    private final ComponentType<EntityStore, HytaleSummons.Mark> type;
    private final HytaleCreatureMemory memory;
    private final SummonService summons;
    private final Predicate<String> encounterLineage;
    private final BiConsumer<String, Throwable> errors;
    private final HytaleActors actors;
    private final RideSpeeds speeds;

    public HytaleAdopted(
            HytaleSummons summonWorld,
            HytaleCreatureMemory memory,
            SummonService summons,
            Predicate<String> encounterLineage,
            BiConsumer<String, Throwable> errors,
            HytaleActors actors,
            Consumer<String> log) {
        this.speeds = new RideSpeeds(log);
        this.actors = actors;
        type = summonWorld.mark();
        this.memory = memory;
        this.summons = summons;
        this.encounterLineage = encounterLineage;
        this.errors = errors;
    }

    @Override
    public Result<Wild> look(UUID body) {
        Ref<EntityStore> ref = loaded.get(body);
        if (ref == null || !ref.isValid()) {
            return notThere();
        }
        Store<EntityStore> store = ref.getStore();
        World world = store.getExternalData().getWorld();
        Supplier<Result<Wild>> read = () -> {
            NPCComponent npc = ref.isValid() ? store.getComponent(ref, NPCComponent.getComponentType()) : null;
            if (npc == null) {
                return notThere();
            }
            HytaleSummons.Mark mark = store.getComponent(ref, type);
            SpawnLineage lineage = store.getComponent(ref, SpawnLineage.getComponentType());
            String role = role(ref, npc, store);
            var refused = Adoptable.refusal(
                    role,
                    store.getComponent(ref, DeathComponent.getComponentType()) != null,
                    mark != null && !mark.adopted,
                    lineage != null && lineage.getLineageId() != null && encounterLineage.test(lineage.getLineageId()));
            if (refused.isPresent()) {
                return Result.failure(refused.get());
            }
            return Result.success(new Wild(
                    body,
                    role,
                    world.getName(),
                    memory.read(body, ref, store),
                    mark == null ? null : mark.record,
                    mark != null && mark.barren));
        };
        return world.isInThread() ? read.get() : Waited.on(world, read, notThere(), PATIENCE);
    }

    // While somebody rides it, Hytale gives a creature the role Empty_Role and keeps its own aside.
    static String role(Ref<EntityStore> ref, NPCComponent npc, ComponentAccessor<EntityStore> store) {
        NPCMountComponent mounted = mount(ref, store);
        return Adoptable.role(npc.getNPCTypeId(), mounted == null ? null : mounted.getOriginalRoleName());
    }

    private static NPCMountComponent mount(Ref<EntityStore> ref, ComponentAccessor<EntityStore> store) {
        return MountPlugin.getInstance() == null ? null : store.getComponent(ref, NPCMountComponent.getComponentType());
    }

    /** Called every second: the right to ride can end while somebody is riding. */
    public void riders() {
        speeds.sweep(System.nanoTime());
        ridden.forEach(body -> later(body, "check a rider", (ref, store) -> dismountStranger(body, ref, store)));
    }

    private void dismountStranger(UUID body, Ref<EntityStore> ref, Store<EntityStore> store) {
        NPCMountComponent mounted = mount(ref, store);
        PlayerRef rider = mounted == null ? null : mounted.getOwnerPlayerRef();
        if (rider == null) {
            ridden.remove(body);
            return;
        }
        Ref<EntityStore> at = rider.getReference();
        if (at == null || !at.isValid() || at.getStore() != store) {
            return;
        }
        Player player = store.getComponent(at, Player.getComponentType());
        NetworkId mount = store.getComponent(ref, NetworkId.getComponentType());
        if (player == null || mount == null || player.getMountEntityId() != mount.getId()) {
            return;
        }
        measure(body, rider.getUuid(), ref, at, store);
        PlayerId who = PlayerId.of(rider.getUuid());
        SummonService.Ride ride = summons.ride(who, body);
        if (ride != SummonService.Ride.YES) {
            MountPlugin.checkDismountNpc(store, at, player);
            summons.dismissal(who, ride).ifPresent(why -> HytalePlayers.say(who, HytalePlayers.words(who, why)));
        }
    }

    private void measure(UUID body, UUID rider, Ref<EntityStore> mount, Ref<EntityStore> at, Store<EntityStore> store) {
        TransformComponent where = store.getComponent(mount, TransformComponent.getComponentType());
        NPCComponent npc = store.getComponent(mount, NPCComponent.getComponentType());
        String kind = npc == null ? null : role(mount, npc, store);
        if (where != null && kind != null) {
            speeds.seen(
                    body,
                    rider,
                    kind,
                    store.getExternalData().getWorld().getName(),
                    teleported(mount, store) + teleported(at, store),
                    where.getPosition().x,
                    where.getPosition().z,
                    System.nanoTime());
        }
    }

    private static long teleported(Ref<EntityStore> ref, Store<EntityStore> store) {
        TeleportRecord record = store.getComponent(ref, TeleportRecord.getComponentType());
        return record == null || record.getLastTeleport() == null
                ? 0
                : record.getLastTeleport().timestampNanos();
    }

    private static Result<Wild> notThere() {
        return Result.failure(Adoptable.notThere());
    }

    @Override
    public Optional<UUID> lookedAt(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    Ref<EntityStore> target = TargetUtil.getTargetEntity(entity, (float) LOOK, store);
                    return target == null || store.getComponent(target, NPCComponent.getComponentType()) == null
                            ? Optional.<UUID>empty()
                            : Optional.ofNullable(store.getComponent(target, UUIDComponent.getComponentType()))
                                    .map(UUIDComponent::getUuid);
                },
                Optional.empty());
    }

    @Override
    public List<UUID> near(PlayerId player, double range) {
        return around(player, range).orElse(List.of());
    }

    @Override
    public Optional<List<UUID>> around(PlayerId player, double range) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    TransformComponent at = store.getComponent(entity, TransformComponent.getComponentType());
                    if (at == null) {
                        return Optional.<List<UUID>>empty();
                    }
                    Map<UUID, Double> found = new HashMap<>();
                    for (Ref<EntityStore> other : TargetUtil.getAllEntitiesInSphere(at.getPosition(), range, store)) {
                        if (store.getComponent(other, NPCComponent.getComponentType()) == null) {
                            continue;
                        }
                        UUIDComponent id = store.getComponent(other, UUIDComponent.getComponentType());
                        TransformComponent where = store.getComponent(other, TransformComponent.getComponentType());
                        if (id != null && where != null) {
                            found.put(id.getUuid(), where.getPosition().distance(at.getPosition()));
                        }
                    }
                    return Optional.of(found.entrySet().stream()
                            .sorted(Map.Entry.comparingByValue())
                            .map(Map.Entry::getKey)
                            .toList());
                },
                Optional.empty());
    }

    @Override
    public void claim(UUID body, UUID record) {
        later(body, "mark an adopted creature", (ref, store) -> {
            store.putComponent(ref, type, mark(body, record));
            actors.follow(body, ref, record);
            if (summons.find(record).map(Individual::isTownsperson).orElse(false)) {
                summons.find(record)
                        .map(Individual::name)
                        .ifPresent(name -> DisplayNameSupport.setDisplayName(ref, name, true, store));
                // Their memory stays on the body, which also says they are a townsperson.
                Individual.Lived kept = summons.lived(body);
                if (kept == null) {
                    summons.lives(body, memory.read(body, ref, store));
                } else {
                    memory.give(body, ref, store, kept);
                    NPCComponent npc = store.getComponent(ref, NPCComponent.getComponentType());
                    if (npc != null) {
                        actors.reappeared(
                                body,
                                role(ref, npc, store),
                                kept,
                                store.getExternalData().getWorld().getName());
                    }
                }
            } else {
                memory.clear(ref, store);
            }
            settle(ref, store);
            summons.find(record)
                    .map(Individual::owner)
                    .ifPresent(owner -> store.putComponent(
                            ref, SpawnLineage.getComponentType(), new SpawnLineage(LINEAGE + owner)));
        });
    }

    private HytaleSummons.Mark mark(UUID body, UUID record) {
        HytaleSummons.Mark mark = new HytaleSummons.Mark(body, record, true);
        mark.barren = summons.revivedBefore(record);
        return mark;
    }

    // Cut loose from what would despawn it or count it as theirs.
    private static void settle(Ref<EntityStore> ref, Store<EntityStore> store) {
        NPCComponent npc = store.getComponent(ref, NPCComponent.getComponentType());
        if (npc != null) {
            npc.setSpawnConfiguration(com.hypixel.hytale.assetstore.map.AssetMapWithIndexes.NOT_FOUND);
        }
        leaveSpawnPoint(ref, store);
        store.tryRemoveComponent(ref, SpawnMarkerReference.getComponentType());
        store.tryRemoveComponent(ref, SpawnBeaconReference.getComponentType());
        store.tryRemoveComponent(ref, FlockMembership.getComponentType());
    }

    // Hytale does this only when the creature is removed (SpawnReferenceSystems), so it is repeated here.
    private static void leaveSpawnPoint(Ref<EntityStore> ref, Store<EntityStore> store) {
        SpawnBeaconReference fromBeacon = store.getComponent(ref, SpawnBeaconReference.getComponentType());
        Ref<EntityStore> beacon =
                fromBeacon == null ? null : fromBeacon.getReference().getEntity(store);
        if (beacon != null) {
            LegacySpawnBeaconComponent spawner =
                    store.getComponent(beacon, LegacySpawnBeaconComponent.getComponentType());
            if (spawner != null && spawner.getSpawnController() != null) {
                spawner.getSpawnController().notifyNPCRemoval(ref, store);
            }
        }
        SpawnMarkerReference fromMarker = store.getComponent(ref, SpawnMarkerReference.getComponentType());
        Ref<EntityStore> point =
                fromMarker == null ? null : fromMarker.getReference().getEntity(store);
        SpawnMarkerEntity marker =
                point == null ? null : store.getComponent(point, SpawnMarkerEntity.getComponentType());
        UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
        if (marker == null || id == null) {
            return;
        }
        int left = Math.max(0, marker.decrementAndGetSpawnCount());
        if (marker.getCachedMarker().getDeactivationDistance() > 0) {
            var others = java.util.Arrays.stream(marker.getNpcReferences())
                    .filter(other -> !id.getUuid().equals(other.getUuid()))
                    .toArray(InvalidatablePersistentRef[]::new);
            marker.setNpcReferences(others);
            left = others.length;
        }
        marker.setSpawnCount(left);
        SpawnMarkerEntity.markForSaving(point, store);
        if (left == 0) {
            marker.completeSpawnedNpcRemoval(
                    store.getResource(WorldTimeResource.getResourceType()).getGameTime());
        }
    }

    @Override
    public boolean loaded(UUID body) {
        Ref<EntityStore> ref = body == null ? null : loaded.get(body);
        return ref != null && ref.isValid();
    }

    @Override
    public Optional<String> spawn(
            PlayerId owner, UUID body, UUID record, String role, String name, BooleanSupplier wanted) {
        return HytalePlayers.ask(
                owner,
                (playerRef, entity, store, world) -> {
                    try {
                        TransformComponent at = store.getComponent(entity, TransformComponent.getComponentType());
                        int index = NPCPlugin.get().getIndex(role);
                        if (at == null || index < 0 || !wanted.getAsBoolean()) {
                            return Optional.<String>empty();
                        }
                        var spawned = NPCPlugin.get()
                                .spawnEntity(
                                        store,
                                        index,
                                        new org.joml.Vector3d(at.getPosition()).add(1.5, 0, 0),
                                        at.getRotation(),
                                        null,
                                        (npc, holder, into) -> {
                                            holder.putComponent(
                                                    UUIDComponent.getComponentType(), new UUIDComponent(body));
                                            holder.putComponent(type, mark(body, record));
                                            if (name != null) {
                                                DisplayNameSupport.setDisplayName(holder, name);
                                            }
                                        },
                                        null);
                        if (spawned == null) {
                            return Optional.<String>empty();
                        }
                        String lineage = LINEAGE + owner.value();
                        if (store.getComponent(entity, SpawnLineage.getComponentType()) == null) {
                            store.putComponent(entity, SpawnLineage.getComponentType(), new SpawnLineage(lineage));
                        }
                        store.putComponent(spawned.first(), SpawnLineage.getComponentType(), new SpawnLineage(lineage));
                        return Optional.of(world.getName());
                    } catch (RuntimeException e) {
                        errors.accept("Could not call an adopted creature for " + playerRef.getUsername(), e);
                        return loaded(body) ? Optional.of(world.getName()) : Optional.<String>empty();
                    }
                },
                Optional.empty());
    }

    @Override
    public void home(UUID body, BlockSpot at) {
        later(body, "bring a camp member home", (ref, store) -> {
            NPCComponent npc = store.getComponent(ref, NPCComponent.getComponentType());
            if (npc != null) {
                npc.setLeashPoint(new org.joml.Vector3d(at.x() + 0.5, at.y(), at.z() + 0.5));
            }
        });
    }

    @Override
    public void aim(UUID body, UUID target) {
        later(body, "point a camp member at its attacker", (ref, store) -> {
            Ref<EntityStore> at = store.getExternalData().getRefFromUUID(target);
            if (at != null && at.isValid() && !at.equals(ref)) {
                MarkedEntitySupport.get(ref, store).setMarkedEntity(HytaleSummons.TARGET_SLOT, at);
            }
        });
    }

    @Override
    public void calm(UUID body, UUID target) {
        later(body, "call a camp member off", (ref, store) -> {
            MarkedEntitySupport marked = MarkedEntitySupport.get(ref, store);
            Ref<EntityStore> at = marked.getMarkedEntityRef(HytaleSummons.TARGET_SLOT);
            UUIDComponent id = at == null ? null : store.getComponent(at, UUIDComponent.getComponentType());
            if (id != null && id.getUuid().equals(target)) {
                marked.setMarkedEntity(HytaleSummons.TARGET_SLOT, null);
            }
        });
    }

    @Override
    public List<UUID> wanderers(BlockSpot centre, String role, int radius) {
        World world = Universe.get().getWorld(centre.world());
        int index = NPCPlugin.get().getIndex(role);
        if (world == null || !world.isInThread() || index < 0) {
            return List.of();
        }
        Store<EntityStore> store = world.getEntityStore().getStore();
        var middle = new org.joml.Vector3d(centre.x() + 0.5, centre.y(), centre.z() + 0.5);
        List<UUID> found = new ArrayList<>();
        for (Ref<EntityStore> other : TargetUtil.getAllEntitiesInSphere(middle, radius, store)) {
            NPCComponent npc = store.getComponent(other, NPCComponent.getComponentType());
            UUIDComponent id = store.getComponent(other, UUIDComponent.getComponentType());
            if (npc != null && id != null && npc.getRoleIndex() == index && store.getComponent(other, type) == null) {
                found.add(id.getUuid());
            }
        }
        return found;
    }

    @Override
    public void enlist(UUID body, UUID record) {
        later(body, "mark a creature that joined a camp", (ref, store) -> {
            HytaleSummons.Mark mark = new HytaleSummons.Mark(body, record, true);
            mark.member = true;
            store.putComponent(ref, type, mark);
            actors.follow(body, ref, record);
            memory.clear(ref, store);
            settle(ref, store);
        });
    }

    @Override
    public boolean stand(UUID body, UUID record, String role, BlockSpot at) {
        World world = Universe.get().getWorld(at.world());
        if (world == null) {
            return false;
        }
        Supplier<Boolean> make = () -> {
            int index = NPCPlugin.get().getIndex(role);
            if (index < 0) {
                return false;
            }
            Store<EntityStore> store = world.getEntityStore().getStore();
            var spawned = NPCPlugin.get()
                    .spawnEntity(
                            store,
                            index,
                            new org.joml.Vector3d(at.x() + 0.5, at.y(), at.z() + 0.5),
                            new Rotation3f(),
                            null,
                            (npc, holder, into) -> {
                                holder.putComponent(UUIDComponent.getComponentType(), new UUIDComponent(body));
                                HytaleSummons.Mark mark = new HytaleSummons.Mark(body, record, true);
                                mark.member = true;
                                holder.putComponent(type, mark);
                            },
                            null);
            if (spawned == null) {
                return false;
            }
            settle(spawned.first(), store);
            return true;
        };
        try {
            return world.isInThread() ? make.get() : Waited.on(world, make, false, PATIENCE);
        } catch (RuntimeException e) {
            errors.accept("Could not make the body of a camp member", e);
            return false;
        }
    }

    @Override
    public void rename(UUID body, String name) {
        later(
                body,
                "rename an adopted creature",
                (ref, store) -> DisplayNameSupport.setDisplayName(ref, name, true, store));
    }

    @Override
    public void remove(UUID body) {
        later(body, "send an adopted creature away", (ref, store) -> store.removeEntity(ref, RemoveReason.REMOVE));
    }

    @Override
    public void release(UUID body, Individual.Lived lived) {
        later(body, "release an adopted creature", (ref, store) -> {
            if (lived != null) {
                memory.give(body, ref, store, lived);
            }
            unmark(ref, store);
        });
    }

    private void unmark(Ref<EntityStore> ref, Store<EntityStore> store) {
        HytaleSummons.Mark mark = store.getComponent(ref, type);
        if (mark != null && mark.barren) {
            HytaleSummons.Mark bare = new HytaleSummons.Mark(mark.body, null, true);
            bare.barren = true;
            store.putComponent(ref, type, bare);
        } else {
            store.tryRemoveComponent(ref, type);
        }
        SpawnLineage lineage = store.getComponent(ref, SpawnLineage.getComponentType());
        if (lineage != null && Adoptable.ourLineage(lineage.getLineageId())) {
            store.removeComponent(ref, SpawnLineage.getComponentType());
        }
    }

    private void later(UUID body, String what, BiConsumer<Ref<EntityStore>, Store<EntityStore>> work) {
        Ref<EntityStore> ref = body == null ? null : loaded.get(body);
        if (ref != null && ref.isValid()) {
            later(ref, what, store -> work.accept(ref, store));
        }
    }

    private void later(Ref<EntityStore> ref, String what, Consumer<Store<EntityStore>> work) {
        Store<EntityStore> store = ref.getStore();
        try {
            store.getExternalData().getWorld().execute(() -> {
                try {
                    if (ref.isValid()) {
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

    /**
     * @return the system that follows creatures entering and leaving the world; register it once
     */
    public RefSystem<EntityStore> bodies() {
        return new Loading();
    }

    /**
     * @return the system that records the death of an adopted creature; register it once
     */
    public DeathSystems.OnDeathSystem deaths() {
        return new Deaths();
    }

    private final class Loading extends RefSystem<EntityStore> {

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
            UUIDComponent id = commands.getComponent(ref, UUIDComponent.getComponentType());
            if (id == null) {
                return;
            }
            UUID body = id.getUuid();
            loaded.put(body, ref);
            // Mounting swaps the creature's role, so it arrives here again with its rider. Looked at afterwards,
            // once Hytale has told the rider and this creature's record is read.
            if (mount(ref, store) != null) {
                ridden.add(body);
                later(ref, "check a rider", into -> dismountStranger(body, ref, into));
            }
            HytaleSummons.Mark mark = commands.getComponent(ref, type);
            if (mark != null && !mark.adopted) {
                return;
            }
            String world = store.getExternalData().getWorld().getName();
            Adoptable.Arrival arrival =
                    Adoptable.arrival(tokens.get(body), mark == null ? null : mark.token, reason == AddReason.LOAD);
            if (mark != null) {
                tokens.put(body, mark.token);
            }
            if (arrival == Adoptable.Arrival.NEW) {
                return;
            }
            UUID record = mark == null ? null : mark.record;
            boolean member = mark != null && mark.member;
            SummonService.Fate fate = arrival == Adoptable.Arrival.MOVED
                    ? summons.adoptedChangedWorld(body, record, world, member)
                    : summons.adoptedArrived(body, record, world, member);
            switch (fate) {
                case REMOVE -> commands.removeEntity(ref, RemoveReason.REMOVE);
                case FREE ->
                    later(ref, "free a creature", into -> {
                        memory.clear(ref, into);
                        unmark(ref, into);
                    });
                case KEEP -> {
                    summons.adoptedMoved(body, world);
                    NPCComponent npc = commands.getComponent(ref, NPCComponent.getComponentType());
                    if (npc != null) {
                        summons.adoptedRole(body, role(ref, npc, store));
                    }
                    if (mark == null) {
                        summons.recordOf(body).ifPresent(found -> claim(body, found.id()));
                    } else {
                        summons.find(mark.record)
                                .map(Individual::name)
                                .ifPresent(name -> DisplayNameSupport.setDisplayName(ref, name, true, commands));
                    }
                }
                case NONE -> {}
            }
        }

        @Override
        public void onEntityRemove(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull RemoveReason reason,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            if (id == null || !loaded.remove(id.getUuid(), ref)) {
                return;
            }
            if (reason != RemoveReason.UNLOAD) {
                tokens.remove(id.getUuid());
            }
            summons.bodyLeft(id.getUuid());
        }
    }

    private final class Deaths extends DeathSystems.OnDeathSystem {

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
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            NPCComponent npc = store.getComponent(ref, NPCComponent.getComponentType());
            if (id == null || npc == null) {
                return;
            }
            try {
                HytaleSummons.Mark mark = store.getComponent(ref, type);
                if (npc.getRole() != null
                        && Adoptable.dropsNothing(summons.dropsNothing(id.getUuid()), mark != null && mark.barren)) {
                    // What Hytale's own drop system sets once it has dropped, so it drops nothing now.
                    npc.getRole().setDeathItemsDropped();
                }
                summons.died(id.getUuid());
            } catch (RuntimeException e) {
                errors.accept("Could not record the death of a creature", e);
            }
        }
    }
}
