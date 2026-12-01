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

    /**
     * Runs actions as a cast of a school of magic: after a wind-up that being hurt breaks, and with the
     * caster's power in that school. Three traits shape it:
     *
     * <ul>
     *   <li>{@code helixcore:power:<school>} adds to what the cast's damage, bursts and healing do: 0.25 is a
     *       quarter more;
     *   <li>{@code helixcore:cast-speed} shortens the wind-up: 0.25 is a quarter less, up to 0.9;
     *   <li>{@code helixcore:steady-casting}, above zero, keeps a cast from being broken.
     * </ul>
     *
     * <p>The school is written in lower case in the trait's id. The default runs the actions at once.
     *
     * @param player the caster
     * @param school the school, such as an ability's category; empty for none
     * @param windUp how long the cast takes; zero for at once
     * @param actions what the cast does
     */
    default void cast(PlayerId player, String school, java.time.Duration windUp, List<Action> actions) {
        run(player, actions);
    }
}
