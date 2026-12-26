package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatValue;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.helixcore.domain.ports.CreatureSight;

/** Reads each watched body on the thread of the world it is in, and keeps the reading for a few seconds. */
public final class HytaleSight implements CreatureSight {

    private static final long FRESH = 3_000;

    private record Seen(Sight sight, long at) {}

    private final Map<UUID, Seen> seen = new ConcurrentHashMap<>();
    private final BiConsumer<String, Throwable> errors;

    public HytaleSight(BiConsumer<String, Throwable> errors) {
        this.errors = errors;
    }

    @Override
    public void watch(Set<UUID> bodies) {
        seen.values().removeIf(old -> System.currentTimeMillis() - old.at() > FRESH);
        if (bodies.isEmpty()) {
            return;
        }
        for (World world : Universe.get().getWorlds().values()) {
            world.execute(() -> {
                try {
                    bodies.forEach(body -> read(world, body));
                } catch (RuntimeException e) {
                    errors.accept("Could not look at the creatures in " + world.getName(), e);
                }
            });
        }
    }

    private void read(World world, UUID body) {
        Ref<EntityStore> ref = world.getEntityStore().getRefFromUUID(body);
        if (ref == null || !ref.isValid()) {
            return;
        }
        Store<EntityStore> store = ref.getStore();
        TransformComponent at = store.getComponent(ref, TransformComponent.getComponentType());
        EntityStatMap stats = store.getComponent(ref, EntityStatMap.getComponentType());
        EntityStatValue health = stats == null ? null : stats.get(DefaultEntityStatTypes.getHealth());
        if (at == null || health == null) {
            return;
        }
        var spot = at.getPosition();
        seen.put(
                body,
                new Seen(
                        new Sight(
                                world.getName(),
                                (int) Math.floor(spot.x()),
                                (int) Math.floor(spot.y()),
                                (int) Math.floor(spot.z()),
                                (int) Math.ceil(health.get()),
                                (int) Math.ceil(health.getMax())),
                        System.currentTimeMillis()));
    }

    @Override
    public Optional<Sight> of(UUID body) {
        Seen last = seen.get(body);
        return last == null || System.currentTimeMillis() - last.at() > FRESH
                ? Optional.empty()
                : Optional.of(last.sight());
    }
}
