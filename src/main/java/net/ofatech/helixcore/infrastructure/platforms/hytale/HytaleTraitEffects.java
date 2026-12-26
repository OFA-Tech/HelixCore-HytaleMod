package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.FlyMode;
import com.hypixel.hytale.server.core.entity.entities.player.movement.MovementManager;
import com.hypixel.hytale.server.core.modules.entity.EntityModule;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.modules.entitystats.modifier.Modifier;
import com.hypixel.hytale.server.core.modules.entitystats.modifier.StaticModifier;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.power.TraitValues;
import net.ofatech.helixcore.domain.ports.TraitEffects;

/**
 * Applies HelixCore's own traits to the game: maximum health, mana and stamina as one named stat modifier each,
 * and movement speed through the movement settings. The way to do both follows AbilityAPI (CC0).
 */
public final class HytaleTraitEffects implements TraitEffects {

    public static final String MAX_HEALTH = "helixcore:max-health";
    public static final String MAX_MANA = "helixcore:max-mana";
    public static final String MAX_STAMINA = "helixcore:max-stamina";
    public static final String MOVE_SPEED = TraitValues.MOVE_SPEED;

    /** Above zero: the player may fly as in creative mode. */
    public static final String FLIGHT = TraitValues.FLIGHT;

    private static final String MODIFIER = "HelixCore_Trait";

    private final BiConsumer<String, Throwable> errors;
    private final Predicate<UUID> frozen;
    private final Function<UUID, Ref<EntityStore>> entities;

    /**
     * @param errors receives what went wrong while applying, so a stat problem never breaks what changed the trait
     */
    public HytaleTraitEffects(BiConsumer<String, Throwable> errors, Predicate<UUID> frozen) {
        this(
                errors,
                id -> {
                    PlayerRef player = Universe.get().getPlayer(id);
                    return player == null ? null : player.getReference();
                },
                frozen);
    }

    /**
     * @param errors receives what went wrong while applying
     * @param entities finds a holder's entity, so NPCs that hold powers get their stat traits too
     */
    public HytaleTraitEffects(
            BiConsumer<String, Throwable> errors, Function<UUID, Ref<EntityStore>> entities, Predicate<UUID> frozen) {
        this.frozen = frozen;
        this.errors = errors;
        this.entities = entities;
    }

    @Override
    public void apply(PlayerId player, Map<String, Double> values) {
        Ref<EntityStore> entity = entities.apply(player.value());
        if (entity == null || !entity.isValid()) {
            return;
        }
        Store<EntityStore> store = entity.getStore();
        store.getExternalData().getWorld().execute(() -> {
            try {
                if (!entity.isValid()) {
                    return;
                }
                EntityStatMap stats = store.getComponent(entity, EntityStatMap.getComponentType());
                if (stats != null) {
                    max(stats, DefaultEntityStatTypes.getHealth(), values.getOrDefault(MAX_HEALTH, 0.0));
                    max(stats, DefaultEntityStatTypes.getMana(), values.getOrDefault(MAX_MANA, 0.0));
                    max(stats, DefaultEntityStatTypes.getStamina(), values.getOrDefault(MAX_STAMINA, 0.0));
                    stats.getStatModifiersManager().scheduleRecalculate();
                }
                // Movement settings are a player thing: an NPC has neither.
                PlayerRef playerRef = store.getComponent(entity, PlayerRef.getComponentType());
                MovementManager movement = playerRef == null
                        ? null
                        : store.getComponent(entity, EntityModule.get().getMovementManagerComponentType());
                if (movement != null) {
                    TraitValues.move(settings(movement, entity, store), values, frozen.test(player.value()));
                    movement.update(playerRef.getPacketHandler());
                }
            } catch (RuntimeException e) {
                errors.accept("Could not apply the traits of " + player.value(), e);
            }
        });
    }

    private static TraitValues.Movement settings(
            MovementManager movement, Ref<EntityStore> entity, Store<EntityStore> store) {
        return new TraitValues.Movement() {
            @Override
            public void allowFlight() {
                movement.getDefaultSettings().fly = FlyMode.Allowed;
                movement.getSettings().fly = FlyMode.Allowed;
            }

            @Override
            public void putBack() {
                movement.refreshDefaultSettings(entity, store);
                movement.applyDefaultSettings();
            }

            @Override
            public float defaultSpeed() {
                return movement.getDefaultSettings().baseSpeed;
            }

            @Override
            public void speed(float speed) {
                movement.getSettings().baseSpeed = speed;
            }
        };
    }

    private static void max(EntityStatMap stats, int index, double bonus) {
        if (index < 0 || index >= stats.size()) {
            return;
        }
        if (!TraitValues.modifies(bonus)) {
            stats.removeModifier(EntityStatMap.Predictable.SELF, index, MODIFIER);
        } else {
            stats.putModifier(
                    EntityStatMap.Predictable.SELF,
                    index,
                    MODIFIER,
                    new StaticModifier(
                            Modifier.ModifierTarget.MAX, StaticModifier.CalculationType.ADDITIVE, (float) bonus));
        }
    }
}
