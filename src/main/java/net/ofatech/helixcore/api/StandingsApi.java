package net.ofatech.helixcore.api;

import java.util.Collection;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.progress.Standing;

/**
 * Values a player's deeds move up and down, such as karma. Skill tree nodes can ask for a range of one (see
 * {@code Requirement.InStanding}), so a good path and an evil path unlock different powers.
 */
public interface StandingsApi {

    /**
     * Registers a standing; one with the same id replaces it.
     *
     * @param standing the standing
     */
    default void register(Standing standing) {
        register(HelixCoreApi.UNNAMED_MOD, 0, standing);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param standing what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Standing standing);

    /**
     * Makes a signal move a standing every time it fires, for the player it fires for.
     *
     * @param signal the signal, such as {@code kill:Villager}
     * @param standingId the standing
     * @param amount how much one firing adds; negative takes away; zero stops it
     */
    void reward(String signal, String standingId, double amount);

    /**
     * Moves a player's standing.
     *
     * @param player the player
     * @param standingId the standing
     * @param amount how much to add; negative takes away
     * @return the standing afterwards, kept between its two ends; zero if it is not registered
     */
    double add(PlayerId player, String standingId, double amount);

    /**
     * @param player the player
     * @param standingId the standing
     * @return the player's value; zero until something moves it
     */
    double of(PlayerId player, String standingId);

    /**
     * @param player the player
     * @param standingId the standing
     * @return the named range the player's value is in
     */
    Optional<Standing.Rank> rank(PlayerId player, String standingId);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * standings a player has no points in are in it.
     *
     * @return every registered standing
     */
    Collection<Standing> registered();
}
