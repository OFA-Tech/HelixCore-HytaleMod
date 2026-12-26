package net.ofatech.helixcore.api;

import java.util.Collection;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.progress.Choice;

/**
 * Classes, jobs, titles: groups of options a player holds one of at a time. Get it with
 * {@link HelixCoreApi#choices()}.
 *
 * <pre>{@code
 * choices.register(new Choice("class", "mymod:mage", "Mage", true, List.of(new Contribution.EnergyAccess("mana"))));
 * choices.register(new Choice("class", "mymod:necromancer", "Necromancer", false, List.of(...)));
 * choices.unlock(playerId, "mymod:necromancer");     // a job-change quest was finished
 * choices.choose(playerId, "mymod:necromancer");
 * }</pre>
 */
public interface ChoicesApi {

    /**
     * Registers an option; registering the same id again replaces it.
     *
     * @param choice the option
     */
    default void register(Choice choice) {
        register(HelixCoreApi.UNNAMED_MOD, 0, choice);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param choice what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Choice choice);

    /**
     * Lets a player choose an option from now on. Fires the signal {@code unlock:<id>} the first time.
     *
     * @param player the player
     * @param choiceId the option's id
     * @return the option, or {@code Choice.Unknown}
     */
    Result<Choice> unlock(PlayerId player, String choiceId);

    /**
     * Makes an option the player's choice in its group, replacing the one they had there. Fires the signal
     * {@code choice:<id>}.
     *
     * @param player the player
     * @param choiceId the option's id
     * @return the option, or {@code Choice.Unknown} or {@code Choice.Locked}
     */
    Result<Choice> choose(PlayerId player, String choiceId);

    /**
     * Leaves a group without a choice.
     *
     * @param player the player
     * @param group the group
     */
    void clear(PlayerId player, String group);

    /**
     * @param player the player
     * @return what they unlocked and what they chose in each group
     */
    Choice.State of(PlayerId player);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * options a player has not unlocked are in it.
     *
     * @return every registered option
     */
    Collection<Choice> registered();
}
