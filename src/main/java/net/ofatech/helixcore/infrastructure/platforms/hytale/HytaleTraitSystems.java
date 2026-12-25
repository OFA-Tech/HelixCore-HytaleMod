package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.dependency.SystemGroupDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.ColorLight;
import com.hypixel.hytale.protocol.ComponentUpdateType;
import com.hypixel.hytale.protocol.DynamicLightUpdate;
import com.hypixel.hytale.server.core.event.events.ecs.BreathingCheckEvent;
import com.hypixel.hytale.server.core.event.events.ecs.DamageBlockEvent;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.entity.component.DynamicLight;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCalculatorSystems;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatValue;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleBiFunction;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * The traits that act inside the game's own event pipeline, read each time they matter. Where each system sits in
 * the damage pipeline follows AbilityAPI (CC0).
 */
public final class HytaleTraitSystems {

    /** Damage of a cause is multiplied by one minus this; negative is a weakness. Followed by the cause's id. */
    public static final String RESISTANCE = "helixcore:resistance-";

    /** Above zero: no fall damage. */
    public static final String FALL_IMMUNITY = "helixcore:fall-immunity";

    /** Above zero: the holder takes no damage at all. For the moments of a dodge or a counter. */
    public static final String INVULNERABLE = "helixcore:invulnerable";

    /** Above zero, the holder cannot be linked to or cursed by another's move. */
    public static final String WARDED = "helixcore:warded";

    /**
     * The part of each hit the holder turns back on whoever dealt it, from 0 to 0.9: a mirror. The holder
     * takes the rest. Capped under 1 so that two mirrors facing each other run down instead of going on forever.
     */
    public static final String REFLECT = "helixcore:reflect";

    /** Above zero: the holder cannot use abilities. */
    public static final String SILENCED = "helixcore:silenced";

    /**
     * The holder's guard, from 1 up: a hit from another holder is stopped whole unless that holder's
     * {@link #PIERCE} is at least as high.
     */
    public static final String GUARD = "helixcore:guard";

    /** How strong a guard the holder's hits get through; zero, the default, gets through none. */
    public static final String PIERCE = "helixcore:pierce";

    /** Prefix: extra damage dealt to anyone with that species tag, as a part of the hit. */
    public static final String BANE = "helixcore:bane-";

    /** Prefix: extra damage taken from anyone with that species tag, as a part of the hit. */
    public static final String WEAKNESS_TO = "helixcore:weakness-to-";

    /** Prefix: extra damage taken from anyone holding the item with that id, as a part of the hit. */
    public static final String WEAKNESS_ITEM = "helixcore:weakness-item-";

    /** Damage the player deals is multiplied by one plus this. */
    public static final String STRENGTH = "helixcore:strength";

    /** Above zero: the player breathes in fluids. */
    public static final String WATER_BREATHING = "helixcore:water-breathing";

    /** Above zero: a hit that would kill leaves a fifth of the player's health instead, once every five minutes. */
    public static final String SECOND_CHANCE = "helixcore:second-chance";

    /** Damage the player does to blocks is multiplied by one plus this. */
    public static final String MINING_HASTE = "helixcore:mining-haste";

    /** Above zero: the player sees in the dark. */
    public static final String DARK_VISION = "helixcore:dark-vision";

    /** Above zero: the player climbs full solid blocks by walking into them. */
    public static final String WALL_CLIMB = "helixcore:wall-climb";

    private HytaleTraitSystems() {}

    /** Resistances, weaknesses and fall immunity of the player who is hit. */
    public static final class Taken extends DamageEventSystem {

        private static final float SECOND_CHANCE_HEALTH = 0.2f;
        private static final long SECOND_CHANCE_COOLDOWN_MILLIS = 300_000;

        private final ToDoubleBiFunction<UUID, String> traits;
        private final BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> who;
        private final Map<UUID, Long> secondChanceReady = new ConcurrentHashMap<>();

        public Taken(ToDoubleBiFunction<UUID, String> traits) {
            this(traits, null);
        }

        /**
         * @param traits a holder's value of a trait
         * @param who the holder an entity is, so NPCs that hold powers resist too; {@code null} for players only
         */
        public Taken(
                ToDoubleBiFunction<UUID, String> traits, BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> who) {
            this.traits = traits;
            this.who = who;
        }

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
                    new SystemDependency<>(Order.AFTER, DamageCalculatorSystems.SequenceModifier.class),
                    new SystemDependency<>(Order.BEFORE, DamageSystems.ApplyDamage.class));
        }

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return who == null ? PlayerRef.getComponentType() : Query.and(EntityStatMap.getComponentType());
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands,
                @Nonnull Damage damage) {
            PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
            UUID uuid = player != null
                    ? player.getUuid()
                    : who == null ? null : who.apply(chunk.getReferenceTo(index), store);
            DamageCause cause = DamageCause.getAssetMap().getAsset(damage.getDamageCauseIndex());
            if (uuid == null || cause == null || cause.getId() == null) {
                return;
            }
            if (traits.applyAsDouble(uuid, INVULNERABLE) > 0) {
                damage.setAmount(0);
                return;
            }
            if ("Fall".equals(cause.getId()) && traits.applyAsDouble(uuid, FALL_IMMUNITY) > 0) {
                damage.setAmount(0);
                return;
            }
            double resistance =
                    traits.applyAsDouble(uuid, RESISTANCE + cause.getId().toLowerCase(Locale.ROOT));
            if (resistance != 0) {
                damage.setAmount((float) Math.max(0, damage.getAmount() * (1 - Math.min(1, resistance))));
            }
            double reflect = Math.min(0.9, traits.applyAsDouble(uuid, REFLECT));
            Ref<EntityStore> me = chunk.getReferenceTo(index);
            if (reflect > 0
                    && damage.getAmount() * reflect >= 0.5
                    && damage.getSource() instanceof Damage.EntitySource source
                    && source.getRef() != null
                    && source.getRef().isValid()
                    && !source.getRef().equals(me)) {
                float back = (float) (damage.getAmount() * reflect);
                damage.setAmount(damage.getAmount() - back);
                DamageSystems.executeDamage(
                        source.getRef(),
                        commands,
                        new Damage(new Damage.EntitySource(me), damage.getDamageCauseIndex(), back));
            }
            duel(uuid, chunk.getComponent(index, EntityStatMap.getComponentType()), store, damage);
            secondChance(uuid, chunk.getComponent(index, EntityStatMap.getComponentType()), damage);
            if (damage.getAmount() > 0) {
                hurt.accept(uuid);
            }
        }

        private volatile java.util.function.Consumer<UUID> hurt = holder -> {};

        /** @param hurt hears a holder who took a hit that did something */
        public void onHurt(java.util.function.Consumer<UUID> hurt) {
            this.hurt = hurt;
        }

        // A hit that would kill leaves the player at a fifth of their health instead, once per cooldown.
        /** Says how much of a hit between two players is done; a duel stops the blow that would kill. */
        @FunctionalInterface
        public interface Blows {
            float allowed(UUID victim, UUID attacker, float amount, float health);
        }

        private volatile Blows blows = (victim, attacker, amount, health) -> amount;
        // The player who answers for a creature's hit; null when none does.
        private volatile BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> striker = (from, store) -> null;

        /**
         * @param blows asked about every hit one player lands on another
         */
        public void blows(Blows blows, BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> striker) {
            this.striker = striker;
            this.blows = blows;
        }

        private void duel(UUID victim, @Nullable EntityStatMap stats, Store<EntityStore> store, Damage damage) {
            EntityStatValue health = stats == null ? null : stats.get(DefaultEntityStatTypes.getHealth());
            if (health == null || !(damage.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> from = source.getRef();
            if (from == null || !from.isValid()) {
                return;
            }
            PlayerRef player = store.getComponent(from, PlayerRef.getComponentType());
            UUID attacker = player != null ? player.getUuid() : striker.apply(from, store);
            if (attacker != null && !attacker.equals(victim)) {
                damage.setAmount(blows.allowed(victim, attacker, damage.getAmount(), health.get()));
            }
        }

        private void secondChance(UUID uuid, @Nullable EntityStatMap stats, Damage damage) {
            EntityStatValue health = stats == null ? null : stats.get(DefaultEntityStatTypes.getHealth());
            long now = System.currentTimeMillis();
            if (health == null
                    || health.getMax() <= 0
                    || damage.getAmount() < health.get()
                    || traits.applyAsDouble(uuid, SECOND_CHANCE) <= 0
                    || now < secondChanceReady.getOrDefault(uuid, 0L)) {
                return;
            }
            float left = SECOND_CHANCE_HEALTH * health.getMax();
            if (health.get() > left) {
                damage.setAmount(health.get() - left);
            } else {
                damage.setAmount(0);
                stats.addStatValue(DefaultEntityStatTypes.getHealth(), left - health.get());
            }
            secondChanceReady.put(uuid, now + SECOND_CHANCE_COOLDOWN_MILLIS);
        }
    }

    /** Mining haste: the damage a player does to blocks. */
    public static final class Mining extends EntityEventSystem<EntityStore, DamageBlockEvent> {

        private final ToDoubleBiFunction<UUID, String> traits;

        public Mining(ToDoubleBiFunction<UUID, String> traits) {
            super(DamageBlockEvent.class);
            this.traits = traits;
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands,
                @Nonnull DamageBlockEvent event) {
            PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
            double haste = player == null ? 0 : traits.applyAsDouble(player.getUuid(), MINING_HASTE);
            if (haste != 0) {
                event.setDamage((float) Math.max(0, event.getDamage() * (1 + haste)));
            }
        }

        @Nullable
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }
    }

    /**
     * Dark vision: a light only the player sees, sent to their own viewer so others do not see them glow. Checked
     * once a second.
     */
    public static final class DarkVision extends EntityTickingSystem<EntityStore> {

        private static final ColorLight LIGHT = new ColorLight((byte) 48, (byte) 255, (byte) 255, (byte) 255);
        private static final int EVERY_TICKS = 20;

        private final ToDoubleBiFunction<UUID, String> traits;
        private final Set<UUID> lit = ConcurrentHashMap.newKeySet();
        private int tick;

        public DarkVision(ToDoubleBiFunction<UUID, String> traits) {
            this.traits = traits;
        }

        @Nullable
        @Override
        public SystemGroup<EntityStore> getGroup() {
            return EntityTrackerSystems.QUEUE_UPDATE_GROUP;
        }

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }

        @Override
        public void tick(
                float dt,
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            if (index == 0) {
                tick = (tick + 1) % EVERY_TICKS;
            }
            Ref<EntityStore> entity = chunk.getReferenceTo(index);
            PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
            if (tick != 0 || player == null || entity == null || !entity.isValid()) {
                return;
            }
            UUID uuid = player.getUuid();
            // A real light the player carries wins: sending ours would replace it for them.
            if (store.getComponent(entity, DynamicLight.getComponentType()) != null) {
                lit.remove(uuid);
                return;
            }
            EntityTrackerSystems.Visible visible =
                    store.getComponent(entity, EntityTrackerSystems.Visible.getComponentType());
            EntityTrackerSystems.EntityViewer self = visible == null ? null : visible.visibleTo.get(entity);
            if (self == null || !self.visible.contains(entity)) {
                return;
            }
            if (traits.applyAsDouble(uuid, DARK_VISION) > 0) {
                if (lit.add(uuid) || visible.newlyVisibleTo.containsKey(entity)) {
                    self.queueUpdate(entity, new DynamicLightUpdate(LIGHT));
                }
            } else if (lit.remove(uuid)) {
                self.queueRemove(entity, ComponentUpdateType.DynamicLight);
            }
        }
    }

    /**
     * What a hit is worth because of who gives it and who takes it: the strength of the one who hits, their bane
     * against the kind they hit, and the weakness of the one hit to their kind and to the item in their hand.
     */
    public static final class Dealt extends DamageEventSystem {

        private final ToDoubleBiFunction<UUID, String> traits;
        private final BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> who;
        private final Function<UUID, Set<String>> tags;
        private volatile BiConsumer<UUID, UUID> hits = (attacker, hurt) -> {};

        /**
         * Says who wants to know about every hit one holder lands on another.
         *
         * @param listener receives the one who hit and the one who was hit; the second is {@code null} for a
         *     creature that holds no powers
         */
        public void onHit(BiConsumer<UUID, UUID> listener) {
            hits = listener;
        }

        public Dealt(ToDoubleBiFunction<UUID, String> traits) {
            this(traits, null);
        }

        public Dealt(
                ToDoubleBiFunction<UUID, String> traits, BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> who) {
            this(traits, who, holder -> Set.of());
        }

        /**
         * @param traits a holder's value of a trait
         * @param who the holder an entity is, so NPCs that hold powers hit harder too; {@code null} for players only
         * @param tags the species tags of a holder, for banes and weaknesses between kinds
         */
        public Dealt(
                ToDoubleBiFunction<UUID, String> traits,
                BiFunction<Ref<EntityStore>, Store<EntityStore>, UUID> who,
                Function<UUID, Set<String>> tags) {
            this.traits = traits;
            this.who = who;
            this.tags = tags;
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
            if (!(damage.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> attacker = source.getRef();
            PlayerRef player = attacker == null || !attacker.isValid()
                    ? null
                    : store.getComponent(attacker, PlayerRef.getComponentType());
            UUID uuid = player != null ? player.getUuid() : who == null ? null : who.apply(attacker, store);
            if (uuid == null) {
                return;
            }
            double more = traits.applyAsDouble(uuid, STRENGTH);
            PlayerRef hurtPlayer = chunk.getComponent(index, PlayerRef.getComponentType());
            UUID hurt = hurtPlayer != null
                    ? hurtPlayer.getUuid()
                    : who == null ? null : who.apply(chunk.getReferenceTo(index), store);
            if (hurt != null) {
                // A guard stops the whole hit unless the technique pierces a guard that strong.
                double guard = traits.applyAsDouble(hurt, GUARD);
                if (guard > 0 && !uuid.equals(hurt) && traits.applyAsDouble(uuid, PIERCE) < guard) {
                    damage.setAmount(0);
                    return;
                }
            }
            if (damage.isCancelled() || damage.getAmount() <= 0) {
                return;
            }
            hits.accept(uuid, hurt);
            if (hurt != null) {
                for (String tag : tags.apply(hurt)) {
                    more += traits.applyAsDouble(uuid, BANE + tag.toLowerCase(Locale.ROOT));
                }
                for (String tag : tags.apply(uuid)) {
                    more += traits.applyAsDouble(hurt, WEAKNESS_TO + tag.toLowerCase(Locale.ROOT));
                }
                InventoryComponent.Hotbar hotbar =
                        store.getComponent(attacker, InventoryComponent.Hotbar.getComponentType());
                ItemStack held = hotbar == null ? null : hotbar.getActiveItem();
                if (!ItemStack.isEmpty(held) && held.getItemId() != null) {
                    more += traits.applyAsDouble(
                            hurt, WEAKNESS_ITEM + held.getItemId().toLowerCase(Locale.ROOT));
                }
            }
            if (more != 0) {
                damage.setAmount((float) Math.max(0, damage.getAmount() * (1 + more)));
            }
        }
    }

    /**
     * Answers the game's question "can this player breathe here": yes in a fluid with water breathing, and no
     * anywhere the air does not fit their body. The game then drains or refills its own breath bar.
     */
    public static final class Breathing extends EntityEventSystem<EntityStore, BreathingCheckEvent> {

        private final ToDoubleBiFunction<UUID, String> traits;
        private final Predicate<UUID> choking;

        /**
         * @param traits a player's value of a trait
         * @param choking whether the air where a player stands does not fit their body; asked every check, so it
         *     must only look something up
         */
        public Breathing(ToDoubleBiFunction<UUID, String> traits, Predicate<UUID> choking) {
            super(BreathingCheckEvent.class);
            this.traits = traits;
            this.choking = choking;
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands,
                @Nonnull BreathingCheckEvent event) {
            PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
            if (event.getFluidId() != 0
                    && player != null
                    && traits.applyAsDouble(player.getUuid(), WATER_BREATHING) > 0) {
                event.setCanBreathe(true);
            } else if (player != null && event.canBreathe() && choking.test(player.getUuid())) {
                event.setCanBreathe(false);
            }
        }

        @Nullable
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }
    }
}
