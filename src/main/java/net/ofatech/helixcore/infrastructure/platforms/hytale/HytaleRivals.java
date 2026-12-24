package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.builtin.instances.config.InstanceWorldConfig;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefChangeSystem;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathSystems;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.spawning.SpawnLineage;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.rival.RivalService;
import net.ofatech.helixcore.domain.model.rival.Killer;

/** Everything HelixCore's rivals touch of Hytale. */
public final class HytaleRivals {

    private final RivalService rivals;
    private final Function<PlayerId, OptionalInt> levels;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param levels the level of a creature; empty for an NPC HelixCore does not follow
     */
    public HytaleRivals(
            RivalService rivals, Function<PlayerId, OptionalInt> levels, BiConsumer<String, Throwable> errors) {
        this.rivals = rivals;
        this.levels = levels;
        this.errors = errors;
    }

    /**
     * @return the system that hears which creature killed a player; register it once
     */
    public RefChangeSystem<EntityStore, DeathComponent> deaths() {
        return new Deaths();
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
                if (rivals.killed(
                                PlayerId.of(dead.getUuid()), killer(killer, npc, id.getUuid(), level.getAsInt(), store))
                        .isPresent()) {
                    commands.tryRemoveEntity(killer, RemoveReason.REMOVE);
                }
            } catch (RuntimeException e) {
                errors.accept("Could not make a rival of what killed " + dead.getUsername(), e);
            }
        }
    }

    private static Killer killer(
            Ref<EntityStore> entity, NPCComponent npc, UUID id, int level, Store<EntityStore> store) {
        var file = NPCPlugin.get().getRoleBuilderInfo(npc.getRoleIndex());
        // Hytale gives a lineage only to what an encounter spawns; HelixCore gives one to what a player calls.
        boolean spawnedFor = store.getComponent(entity, SpawnLineage.getComponentType()) != null;
        boolean instance =
                InstanceWorldConfig.get(store.getExternalData().getWorld().getWorldConfig()) != null;
        return Killer.of(
                id,
                npc.getNPCTypeId(),
                level,
                file == null || file.getPath() == null ? "" : file.getPath().toString(),
                spawnedFor,
                instance);
    }
}
