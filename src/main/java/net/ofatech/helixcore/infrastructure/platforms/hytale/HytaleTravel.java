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

    /** The id every place made from a warp of the game begins with. */
    public static final String WARP = "warp:";

    /**
     * @return the game's warps, each as a place of the player who made it; none if the game has none or its
     *     warps cannot be read
     */
    // The game marks its warps as deprecated without naming what replaces them; this is the one use.
    @SuppressWarnings("deprecation")
    public java.util.List<Waypoint.Owned> warps() {
        java.util.List<Waypoint.Owned> places = new java.util.ArrayList<>();
        try {
            var plugin = com.hypixel.hytale.builtin.teleport.TeleportPlugin.get();
            if (plugin == null || !plugin.isWarpsLoaded()) {
                return places;
            }
            for (com.hypixel.hytale.builtin.teleport.Warp warp :
                    java.util.List.copyOf(plugin.getWarps().values())) {
                if (warp.getId() == null || warp.getCreator() == null || warp.getTransform() == null) {
                    continue;
                }
                var at = warp.getTransform().getPosition();
                places.add(new Waypoint.Owned(
                        new Waypoint(
                                WARP + warp.getId(),
                                warp.getId(),
                                warp.getWorld() == null ? "" : warp.getWorld(),
                                at.x,
                                at.y,
                                at.z,
                                Optional.empty(),
                                false),
                        warp.getCreator()));
            }
        } catch (RuntimeException e) {
            errors.accept("Could not read the game's warps", e);
        }
        return places;
    }
}
