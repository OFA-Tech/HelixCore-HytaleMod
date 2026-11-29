package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatValue;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.ports.Energy;

/** The game's own Mana stat. Other energies are not known yet, so players have none of them. */
public final class HytaleEnergy implements Energy {

    public static final String MANA = "mana";

    @Override
    public double available(PlayerId player, String resource) {
        if (!MANA.equals(resource)) {
            return 0;
        }
        return onWorldThread(player, stats -> {
            EntityStatValue mana = stats.get(DefaultEntityStatTypes.getMana());
            return mana == null ? 0.0 : (double) mana.get();
        });
    }

    @Override
    public void spend(PlayerId player, String resource, double amount) {
        if (MANA.equals(resource)) {
            onWorldThread(player, stats ->
                    (double) stats.subtractStatValue(DefaultEntityStatTypes.getMana(), (float) amount));
        }
    }

    // Stats may only be touched on the player's world thread; callers come from key presses on other threads.
    private static double onWorldThread(PlayerId player, Function<EntityStatMap, Double> work) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> ref = playerRef == null ? null : playerRef.getReference();
        if (ref == null || !ref.isValid()) {
            return 0;
        }
        World world = ref.getStore().getExternalData().getWorld();
        if (world.isInThread()) {
            return read(ref, work);
        }
        try {
            return CompletableFuture.supplyAsync(() -> read(ref, work), world).get(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        } catch (ExecutionException | TimeoutException e) {
            return 0;
        }
    }

    private static double read(Ref<EntityStore> ref, Function<EntityStatMap, Double> work) {
        if (!ref.isValid()) {
            return 0;
        }
        EntityStatMap stats = ref.getStore().getComponent(ref, EntityStatMap.getComponentType());
        return stats == null ? 0 : work.apply(stats);
    }
}
