package net.ofatech.helixcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.event.Subscription;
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
    default void register(Drill drill) {
        register(HelixCoreApi.UNNAMED_MOD, 0, drill);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param drill what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Drill drill);

    /**
     * Opens a drill's page for a player.
     *
     * @return false if there is no such drill
     */
    boolean open(PlayerId player, String drillId);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * whether a player may train one is not said here.
     *
     * @return every registered drill
     */
    List<Drill> drills();
}
