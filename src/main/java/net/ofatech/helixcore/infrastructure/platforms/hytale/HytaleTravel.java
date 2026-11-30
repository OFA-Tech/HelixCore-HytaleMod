package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.Places;
import net.ofatech.helixcore.domain.ports.Traveller;
import org.joml.Vector3d;

/** Teleports a player to a waypoint, in their world or another. */
public final class HytaleTravel implements Traveller, Places {

    private final BiConsumer<String, Throwable> errors;

    public HytaleTravel(BiConsumer<String, Throwable> errors) {
        this.errors = errors;
    }

    @Override
    public Optional<Home.Spot> where(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    TransformComponent at = store.getComponent(entity, TransformComponent.getComponentType());
                    return at == null
                            ? Optional.<Home.Spot>empty()
                            : Optional.of(new Home.Spot(
                                    world.getName(), at.getPosition().x, at.getPosition().y, at.getPosition().z));
                },
                Optional.empty());
    }

    @Override
    public void move(PlayerId player, Home.Spot to) {
        HytalePlayers.tell(player, (playerRef, entity, store, world) -> {
            try {
                TransformComponent at = store.getComponent(entity, TransformComponent.getComponentType());
                if (at != null && world.getName().equals(to.world())) {
                    store.putComponent(
                            entity,
                            Teleport.getComponentType(),
                            Teleport.createForPlayer(world, new Vector3d(to.x(), to.y(), to.z()), at.getRotation()));
                }
            } catch (RuntimeException e) {
                errors.accept("Could not move " + playerRef.getUsername(), e);
            }
            return null;
        });
    }

    @Override
    public boolean send(PlayerId player, Waypoint to) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    try {
                        World target =
                                to.world().isEmpty() ? world : Universe.get().getWorld(to.world());
                        TransformComponent at = store.getComponent(entity, TransformComponent.getComponentType());
                        if (target == null || at == null) {
                            return false;
                        }
                        store.putComponent(
                                entity,
                                Teleport.getComponentType(),
                                Teleport.createForPlayer(
                                        target, new Vector3d(to.x(), to.y(), to.z()), at.getRotation()));
                        return true;
                    } catch (RuntimeException e) {
                        errors.accept("Could not send " + playerRef.getUsername() + " to " + to.id(), e);
                        return false;
                    }
                },
                false);
    }
}
