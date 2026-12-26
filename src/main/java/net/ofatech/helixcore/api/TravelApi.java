package net.ofatech.helixcore.api;

import java.util.Collection;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.world.Waypoint;

/**
 * Places players find and travel between: teleport crystals, gates between floors, the way home. HelixCore
 * fires the signal {@code discover:<id>} when a player finds one.
 */
public interface TravelApi {

    /**
     * Registers a place; one with the same id replaces the first.
     *
     * @param waypoint the place
     */
    default void register(Waypoint waypoint) {
        register(HelixCoreApi.UNNAMED_MOD, 0, waypoint);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param waypoint what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Waypoint waypoint);

    /**
     * Marks a place as found by a player.
     *
     * @return whether it was new to them
     */
    boolean discover(PlayerId player, String waypointId);

    /**
     * Sends a player to a place they have found, for its fee.
     *
     * @return the place, or {@code Travel.Unknown}, {@code Travel.NotFound} (they have not been there),
     *     {@code Travel.Fee} or {@code Travel.Failed}
     */
    Result<Waypoint> travel(PlayerId player, String waypointId);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * places a player has not found, and places that belong to other players, are in it.
     *
     * @return every registered place, by id
     */
    Collection<Waypoint> registered();
}
