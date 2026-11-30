package net.ofatech.helixcore.api;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.progress.Drill;

/**
 * Training minigames: a player plays a {@link Drill} on a page and is paid in an energy for the points. Raise
 * what a player earns with the trait {@code helixcore:training-gain} (a multiplier, 1 by default): a weighted
 * suit, a gravity room, a teacher nearby.
 */
public interface TrainingApi {

    /**
     * Registers a drill; one with the same id replaces the first. Players start it from the Training tab of
     * their character page, with {@code /hx-train}, or from an ability with the action {@code Action.Train}.
     *
     * @param drill the drill
     */
    void register(Drill drill);

    /**
     * Opens a drill's page for a player.
     *
     * @return false if there is no such drill
     */
    boolean open(PlayerId player, String drillId);
}
