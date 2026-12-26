package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.function.BiConsumer;
import net.ofatech.helixcore.application.summon.Stances;
import org.joml.Vector3d;

/** Holds creatures to their orders, each on the thread of the world it is in. */
public final class HytaleStances {

    private final Stances stances;
    private final BiConsumer<String, Throwable> errors;

    public HytaleStances(Stances stances, BiConsumer<String, Throwable> errors) {
        this.stances = stances;
        this.errors = errors;
    }

    public void tick() {
        var ordered = stances.ordered();
        if (ordered.isEmpty()) {
            return;
        }
        for (World world : Universe.get().getWorlds().values()) {
            world.execute(() -> ordered.forEach(one -> {
                try {
                    hold(world, one);
                } catch (RuntimeException e) {
                    errors.accept("Could not hold a creature to its order in " + world.getName(), e);
                }
            }));
        }
    }

    private void hold(World world, Stances.Ordered one) {
        Ref<EntityStore> ref = world.getEntityStore().getRefFromUUID(one.body());
        if (ref == null || !ref.isValid()) {
            return;
        }
        Store<EntityStore> store = ref.getStore();
        TransformComponent at = store.getComponent(ref, TransformComponent.getComponentType());
        NPCComponent npc = store.getComponent(ref, NPCComponent.getComponentType());
        if (at == null || npc == null) {
            return;
        }
        Ref<EntityStore> owner =
                world.getEntityStore().getRefFromUUID(one.owner().value());
        TransformComponent there = owner == null || !owner.isValid()
                ? null
                : store.getComponent(owner, TransformComponent.getComponentType());
        var move = stances.step(
                one.body(),
                world.getName(),
                point(at.getPosition()),
                there == null ? null : point(there.getPosition()));
        if (move.leash() != null) {
            npc.setLeashPoint(vector(move.leash()));
        }
        if (move.teleport() != null) {
            store.putComponent(
                    ref, Teleport.getComponentType(), new Teleport(vector(move.teleport()), at.getRotation()));
        }
    }

    private static Stances.Point point(org.joml.Vector3dc at) {
        return new Stances.Point(at.x(), at.y(), at.z());
    }

    private static Vector3d vector(Stances.Point at) {
        return new Vector3d(at.x(), at.y(), at.z());
    }
}
