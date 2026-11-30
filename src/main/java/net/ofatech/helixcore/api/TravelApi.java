package net.ofatech.helixcore.api;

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
    void register(Waypoint waypoint);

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
}
