package net.ofatech.helixcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Reaction;

/**
 * Runs actions: damage, healing, effects, pushes, projectiles, sounds and the rest of what an ability does, as
 * data. Get it with {@link HelixCoreApi#actions()}; {@code api.kit.ScriptedAbility} uses it for you.
 */
public interface ActionsApi {

    /**
     * Runs actions in order for a player. An action that cannot be done, such as one naming an effect the game
     * does not have, is skipped and logged; the rest still run.
     *
     * @param player the player
     * @param actions what to do
     */
    void run(PlayerId player, List<Action> actions);

    /**
     * Runs actions for a player every time a signal fires for them: a quest's rewards on {@code quest:<id>}, a
     * penalty on {@code death}, gold on {@code kill}. Several reactions to one signal all run, in the order given.
     *
     * @param signal the signal's name
     * @param actions what to do for the player the signal fired for
     */
    void on(String signal, List<Action> actions);

    /**
     * Registers what happens when marks meet on one target. See {@link Reaction}.
     *
     * @param reaction the reaction; one with the same id replaces the first
     */
    default void react(Reaction reaction) {}
}
