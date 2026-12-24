package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EcsEvent;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.component.system.ICancellableEcsEvent;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.event.events.ecs.CraftRecipeEvent;
import com.hypixel.hytale.server.core.event.events.ecs.DiscoverZoneEvent;
import com.hypixel.hytale.server.core.event.events.ecs.DropItemEvent;
import com.hypixel.hytale.server.core.event.events.ecs.InteractivelyPickupItemEvent;
import com.hypixel.hytale.server.core.event.events.ecs.InventoryChangeEvent;
import com.hypixel.hytale.server.core.event.events.ecs.RespawnEvent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.interaction.event.InteractionChainStartEvent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.progress.SignalService;

/**
 * Turns what the game announces about a player into signals, so quests, journeys and standings can count them:
 * crafting, finding a zone, picking up and dropping items, coming back to life, and starting one of the game's
 * own attacks.
 */
public final class HytaleSignals {

    /** Hears a signal: the player, its name and how many. */
    @FunctionalInterface
    public interface Signal {
        void fire(PlayerId player, String name, int amount);
    }

    private final Signal signal;
    private final BiConsumer<String, Throwable> errors;

    public HytaleSignals(Signal signal, BiConsumer<String, Throwable> errors) {
        this.signal = signal;
        this.errors = errors;
    }

    /**
     * @param inventory hears a player whose inventory changed
     * @return the systems to register with the game
     */
    public List<EntityEventSystem<EntityStore, ?>> systems(Consumer<PlayerId> inventory) {
        return List.of(
                new Heard<CraftRecipeEvent.Post>(CraftRecipeEvent.Post.class, errors, (player, event) -> {
                    var made = event.getCraftedRecipe() == null
                            ? null
                            : event.getCraftedRecipe().getPrimaryOutput();
                    signal.fire(player, "craft", event.getQuantity());
                    if (made != null && made.getItemId() != null) {
                        signal.fire(player, "craft:" + made.getItemId(), event.getQuantity());
                    }
                }) {},
                new Heard<DiscoverZoneEvent.Display>(DiscoverZoneEvent.Display.class, errors, (player, event) -> {
                    signal.fire(player, "zone", 1);
                    signal.fire(player, "zone:" + event.getDiscoveryInfo().zoneName(), 1);
                }) {},
                new Heard<InteractivelyPickupItemEvent>(InteractivelyPickupItemEvent.class, errors, (player, event) -> {
                    if (event.getItemStack() != null) {
                        signal.fire(
                                player,
                                "pickup:" + event.getItemStack().getItemId(),
                                event.getItemStack().getQuantity());
                    }
                }) {},
                new Heard<DropItemEvent.Drop>(DropItemEvent.Drop.class, errors, (player, event) -> {
                    if (event.getItemStack() != null) {
                        signal.fire(
                                player,
                                "drop:" + event.getItemStack().getItemId(),
                                event.getItemStack().getQuantity());
                    }
                }) {},
                new Heard<RespawnEvent>(
                        RespawnEvent.class, errors, (player, event) -> signal.fire(player, "respawn", 1)) {},
                new Heard<InteractionChainStartEvent>(InteractionChainStartEvent.class, errors, (player, event) -> {
                    // Only the main attack: every other interaction would drown the quests in signals.
                    if (event.getType() == InteractionType.Primary && event.getRootInteractionId() != null) {
                        signal.fire(player, "swing", 1);
                        signal.fire(player, "swing:" + event.getRootInteractionId(), 1);
                    }
                }) {},
                new Heard<InventoryChangeEvent>(
                        InventoryChangeEvent.class, errors, (player, event) -> inventory.accept(player)) {});
    }

    /**
     * What is known about damage.
     *
     * @param other who is on the other side, if anybody
     */
    static SignalService.Details details(
            @Nullable Damage damage, @Nullable Ref<EntityStore> other, Store<EntityStore> store) {
        boolean there = other != null && other.isValid();
        UUIDComponent id = there ? store.getComponent(other, UUIDComponent.getComponentType()) : null;
        NPCComponent npc = there ? store.getComponent(other, NPCComponent.getComponentType()) : null;
        boolean player = there && store.getComponent(other, PlayerRef.getComponentType()) != null;
        DamageCause cause = damage == null ? null : DamageCause.getAssetMap().getAsset(damage.getDamageCauseIndex());
        return new SignalService.Details(
                id == null ? null : PlayerId.of(id.getUuid()),
                player ? "player" : npc == null ? null : npc.getNPCTypeId(),
                damage == null ? null : (double) damage.getAmount(),
                cause == null ? null : cause.getId(),
                null);
    }

    static void half(String name, Runnable work, Set<String> failed, BiConsumer<String, Throwable> errors) {
        try {
            work.run();
        } catch (RuntimeException | LinkageError e) {
            // Once: this runs on every blow.
            if (failed.add(name)) {
                errors.accept("Could not count a " + name + " blow; this is logged once", e);
            }
        }
    }

    /**
     * Hears the damage that was really done: {@code hit} for the player who did it, {@code hurt} for the player it was
     * done to, or {@code harmed} if nobody did it, such as a fall.
     */
    public static final class Blows extends DamageEventSystem {

        /** Hears one side of it. */
        @FunctionalInterface
        public interface Listener {
            void heard(PlayerId player, String signal, SignalService.Details details);
        }

        private final Listener listener;
        private final Predicate<String> listened;
        private final BiConsumer<String, Throwable> errors;
        private final Set<String> failed = java.util.concurrent.ConcurrentHashMap.newKeySet();

        /**
         * @param listened whether any mod listens to a signal; without one, no details are gathered
         */
        public Blows(Listener listener, Predicate<String> listened, BiConsumer<String, Throwable> errors) {
            this.listener = listener;
            this.listened = listened;
            this.errors = errors;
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
            if (damage.isCancelled() || damage.getAmount() <= 0) {
                return;
            }
            heard(index, chunk, store, damage);
        }

        private void heard(int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, Damage damage) {
            boolean done = damage.getSource() instanceof Damage.EntitySource;
            Ref<EntityStore> attacker =
                    damage.getSource() instanceof Damage.EntitySource source ? source.getRef() : null;
            half(
                    "hit",
                    () -> {
                        PlayerRef hitter = attacker == null || !attacker.isValid()
                                ? null
                                : store.getComponent(attacker, PlayerRef.getComponentType());
                        if (hitter != null) {
                            listener.heard(
                                    PlayerId.of(hitter.getUuid()),
                                    "hit",
                                    listened.test("hit")
                                            ? details(damage, chunk.getReferenceTo(index), store)
                                            : SignalService.Details.NONE);
                        }
                    },
                    failed,
                    errors);
            half(
                    "hurt",
                    () -> {
                        PlayerRef hurt = chunk.getComponent(index, PlayerRef.getComponentType());
                        if (hurt != null) {
                            // An attacker who is gone by now, as behind an old arrow, still did it.
                            String name = done ? "hurt" : "harmed";
                            listener.heard(
                                    PlayerId.of(hurt.getUuid()),
                                    name,
                                    listened.test(name)
                                            ? details(damage, attacker, store)
                                            : SignalService.Details.NONE);
                        }
                    },
                    failed,
                    errors);
        }
    }

    /**
     * One event of the game, heard for players. The game refuses two systems of one class, so each use is an
     * anonymous class of its own: the braces after each {@code new Heard} are not decoration.
     */
    private abstract static class Heard<E extends EcsEvent> extends EntityEventSystem<EntityStore, E> {

        private final Class<E> type;
        private final BiConsumer<String, Throwable> errors;
        private final BiConsumer<PlayerId, E> heard;

        Heard(Class<E> type, BiConsumer<String, Throwable> errors, BiConsumer<PlayerId, E> heard) {
            super(type);
            this.type = type;
            this.errors = errors;
            this.heard = heard;
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands,
                @Nonnull E event) {
            PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
            if (player == null || (event instanceof ICancellableEcsEvent stopped && stopped.isCancelled())) {
                return;
            }
            try {
                heard.accept(PlayerId.of(player.getUuid()), event);
            } catch (RuntimeException e) {
                errors.accept("Could not count " + type.getSimpleName(), e);
            }
        }

        @Nullable
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }
    }
}
