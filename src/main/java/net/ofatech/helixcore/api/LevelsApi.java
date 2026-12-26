package net.ofatech.helixcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.progress.Leveling;

/**
 * Levels, experience, attributes and ranks. Get it with {@link HelixCoreApi#levels()}.
 *
 * <pre>{@code
 * levels.configure(new Leveling(100, 100, 1.1, 3, 1));
 * levels.reward("kill", 10);                       // every kill is worth 10 experience
 * levels.register(new Leveling.Attribute("mymod:strength", "Strength", 99,
 *         List.of(new Leveling.Attribute.Scaling("helixcore:strength", 0, 0.02))));
 * levels.register(new Leveling.Rank("mymod:rank-s", "S", 80, List.of()));
 * }</pre>
 *
 * A level gained pays attribute points and skill points and fires the signals {@code level-up} and
 * {@code level:<n>}.
 */
public interface LevelsApi {

    /**
     * Sets how players level up; until this is called {@link Leveling#DEFAULT} applies.
     *
     * @param leveling the curve and what a level pays
     */
    void configure(Leveling leveling);

    /**
     * Registers an attribute; registering the same id again replaces it and keeps the points players put in.
     *
     * @param attribute the attribute
     */
    default void register(Leveling.Attribute attribute) {
        register(HelixCoreApi.UNNAMED_MOD, 0, attribute);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param attribute what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Leveling.Attribute attribute);

    /**
     * Registers a rank; registering the same id again replaces it.
     *
     * @param rank the rank
     */
    default void register(Leveling.Rank rank) {
        register(HelixCoreApi.UNNAMED_MOD, 0, rank);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param rank what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Leveling.Rank rank);

    /**
     * Registers a milestone; registering the same id again replaces it.
     *
     * @param milestone the milestone
     */
    default void register(Leveling.Milestone milestone) {
        register(HelixCoreApi.UNNAMED_MOD, 0, milestone);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param milestone what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Leveling.Milestone milestone);

    /**
     * Makes a signal worth experience each time it fires, times its amount. HelixCore fires {@code kill} and
     * {@code kill:<what>}, {@code ability:<id>}, {@code combo:<id>}, {@code form:<id>} and {@code quest:<id>}.
     *
     * @param signal the signal's name
     * @param xp the experience for one; zero or less stops rewarding it
     */
    void reward(String signal, long xp);

    /**
     * @param player the player
     * @param xp experience to give; zero or less does nothing
     * @return their level afterwards
     */
    Leveling.State addXp(PlayerId player, long xp);

    /**
     * Spends a player's attribute points.
     *
     * @param player the player
     * @param attributeId where to put the points
     * @param points how many
     * @return their level afterwards, or {@code Levels.UnknownAttribute}, {@code Levels.NotEnoughPoints} or
     *     {@code Levels.AttributeFull}
     */
    Result<Leveling.State> spend(PlayerId player, String attributeId, int points);

    /**
     * Sets what an attribute gives for one trait with every point in it. Kept in a file of HelixCore's; the pack or
     * mod that registers the attribute is not changed. Players in the game get it at once.
     *
     * @param attributeId the attribute
     * @param traitId one of the traits it raises
     * @param bonus the bonus at its maximum
     * @return {@code Levels.UnknownAttribute}, {@code Levels.UnknownTrait}, {@code Levels.BadBonus} or
     *     {@code Levels.NotSaved} when refused
     */
    Result<Void> setMaximum(String attributeId, String traitId, double bonus);

    /**
     * Goes back to what the pack or mod says.
     *
     * @param attributeId the attribute
     * @param traitId the trait
     * @return {@code Levels.UnknownAttribute}, {@code Levels.UnknownTrait} or {@code Levels.NotSaved} when refused
     */
    Result<Void> clearMaximum(String attributeId, String traitId);

    /**
     * @param attributeId the attribute
     * @return what each trait it raises gives at its maximum now, or {@code Levels.UnknownAttribute}
     */
    Result<java.util.List<Leveling.Maximum>> maximums(String attributeId);

    /**
     * @param player the player
     * @return their level, experience and attribute points
     */
    Leveling.State of(PlayerId player);

    /**
     * @param player the player
     * @return the rank with the highest level they have reached, if any
     */
    Optional<Leveling.Rank> rank(PlayerId player);
}
