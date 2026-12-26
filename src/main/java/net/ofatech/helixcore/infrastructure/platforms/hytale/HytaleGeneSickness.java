package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.DelayedEntitySystem;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.function.Consumer;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Once a second for each player in a world: who they are. */
public final class HytaleGeneSickness extends DelayedEntitySystem<EntityStore> {

    private final Consumer<PlayerId> second;

    public HytaleGeneSickness(Consumer<PlayerId> second) {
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
        second.accept(PlayerId.of(player.getUuid()));
    }
}
