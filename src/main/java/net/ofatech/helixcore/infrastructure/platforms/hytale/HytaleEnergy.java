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

    private final Charge charge;

    /** @param log told once when an energy cannot be taken because a world does not answer */
    public HytaleEnergy(java.util.function.Consumer<String> log) {
        charge = new Charge(log);
    }

    /** Called when a player leaves. */
    public void forget(PlayerId player) {
        charge.forget(player);
    }

    public static final String MANA = "mana";

    /** The game's own stats an ability can cost: {@code mana}, {@code stamina} and {@code health}. */
    private static int stat(String resource) {
        return switch (resource) {
            case MANA -> DefaultEntityStatTypes.getMana();
            case "stamina" -> DefaultEntityStatTypes.getStamina();
            case "health" -> DefaultEntityStatTypes.getHealth();
            default -> -1;
        };
    }

    @Override
    public double available(PlayerId player, String resource) {
        int stat = stat(resource);
        if (stat < 0) {
            return 0;
        }
        return onWorldThread(player, stats -> {
            EntityStatValue value = stats.get(stat);
            return value == null ? 0.0 : (double) value.get();
        });
    }

    @Override
    public boolean spend(PlayerId player, String resource, double amount) {
        int stat = stat(resource);
        if (stat < 0) {
            return false;
        }
        // A world that does not get to it in time never does, so a no stays a no.
        return charge.take(
                player,
                () -> HytalePlayers.ask(
                        player,
                        (playerRef, entity, store, world) -> {
                            EntityStatMap stats = store.getComponent(entity, EntityStatMap.getComponentType());
                            EntityStatValue value = stats == null ? null : stats.get(stat);
                            if (value == null || !Charge.covers(value.get(), (float) amount)) {
                                return false;
                            }
                            stats.subtractStatValue(stat, (float) amount);
                            return true;
                        },
                        (Boolean) null));
    }

    private static Ref<EntityStore> ref(PlayerId player) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> ref = playerRef == null ? null : playerRef.getReference();
        return ref == null || !ref.isValid() ? null : ref;
    }

    // Stats may only be touched on the player's world thread; callers come from key presses on other threads.
    private static double onWorldThread(PlayerId player, Function<EntityStatMap, Double> work) {
        Ref<EntityStore> ref = ref(player);
        if (ref == null) {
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
