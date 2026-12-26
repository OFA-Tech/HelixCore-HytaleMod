package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathSystems;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.function.Consumer;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;

/** A death cancels a gene change that was still to come. */
public final class HytaleGeneDeaths extends DeathSystems.OnDeathSystem {

    private final Consumer<PlayerId> died;

    public HytaleGeneDeaths(Consumer<PlayerId> died) {
        this.died = died;
    }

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
            died.accept(PlayerId.of(dead.getUuid()));
        }
    }
}
