package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;

/** What conditions ask about a player in the world. A player who is not in a world answers the quiet default. */
public interface PlayerFacts {

    /**
     * @param player the player
     * @return whether it is day and the sky above them is open; {@code false} if unknown
     */
    boolean inSunlight(PlayerId player);

    /**
     * @param player the player
     * @return their health as a part of their maximum, from 0 to 1; 1 if unknown
     */
    double healthFraction(PlayerId player);

    /**
     * @param player the player
     * @return whether it is night where they are; {@code false} if unknown
     */
    boolean night(PlayerId player);

    /**
     * @param player the player
     * @return the day of the world they are in, counted from its beginning; 0 if unknown
     */
    default long day(PlayerId player) {
        return 0;
    }

    /**
     * @param player the player
     * @return the phase of the game's own moon where they are, as the game numbers it; 0 if unknown
     */
    default int moonPhase(PlayerId player) {
        return 0;
    }

    /**
     * @param player the player
     * @return the id of the world-generation zone they stand in; {@code -1} if unknown or the world has no zones
     */
    default int zone(PlayerId player) {
        return -1;
    }
}
