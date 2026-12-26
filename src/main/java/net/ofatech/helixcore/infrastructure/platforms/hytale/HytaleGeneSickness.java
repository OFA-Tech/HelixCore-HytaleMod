package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.builtin.triggervolumes.TriggerVolumesPlugin;
import com.hypixel.hytale.builtin.triggervolumes.effect.builtin.rules.NoDamageRule;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.DelayedEntitySystem;
import com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.modules.entity.component.Intangible;
import com.hypixel.hytale.server.core.modules.entity.component.Invulnerable;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.function.BiConsumer;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Once a second for each player in a world: who they are and whether anything can hurt them now. */
public final class HytaleGeneSickness extends DelayedEntitySystem<EntityStore> {

    private final BiConsumer<PlayerId, Boolean> second;

    public HytaleGeneSickness(BiConsumer<PlayerId, Boolean> second) {
        super(1);
        this.second = second;
    }

    @Nonnull
    @Override
    public Query<EntityStore> getQuery() {
        return PlayerRef.getComponentType();
    }

    @Override
    public void tick(
            float seconds,
            int index,
            @Nonnull ArchetypeChunk<EntityStore> chunk,
            @Nonnull Store<EntityStore> store,
            @Nonnull CommandBuffer<EntityStore> commands) {
        PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
        second.accept(PlayerId.of(player.getUuid()), canBeHurt(index, chunk, commands));
    }

    // ScienceCore holds a sickness while a player cannot be hurt and does not tell, so this asks what it asks.
    private static boolean canBeHurt(
            int index, ArchetypeChunk<EntityStore> chunk, CommandBuffer<EntityStore> commands) {
        Player self = chunk.getComponent(index, Player.getComponentType());
        EffectControllerComponent effects = chunk.getComponent(index, EffectControllerComponent.getComponentType());
        if (chunk.getArchetype().contains(Invulnerable.getComponentType())
                || chunk.getArchetype().contains(Intangible.getComponentType())
                || effects != null && effects.isInvulnerable()
                || self != null && self.hasSpawnProtection()
                || commands.getExternalData()
                        .getWorld()
                        .getGameplayConfig()
                        .getCombatConfig()
                        .isPlayerIncomingDamageDisabled()) {
            return false;
        }
        TriggerVolumesPlugin zones = TriggerVolumesPlugin.get();
        TransformComponent place = chunk.getComponent(index, TransformComponent.getComponentType());
        return zones == null
                || place == null
                || commands
                        .getResource(zones.getManagerResourceType())
                        .getActiveRules(place.getPosition(), NoDamageRule.class)
                        .stream()
                        .noneMatch(rule -> !rule.isPvpOnly() && rule.protects("Player"));
    }
}
