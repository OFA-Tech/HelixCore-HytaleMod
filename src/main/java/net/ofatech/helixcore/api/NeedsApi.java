package net.ofatech.helixcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.need.Air;
import net.ofatech.helixcore.domain.model.need.Breath;
import net.ofatech.helixcore.domain.model.need.Need;
import net.ofatech.helixcore.domain.model.need.Rating;
import net.ofatech.helixcore.domain.model.need.Stronger;
import net.ofatech.helixcore.domain.model.need.Weakness;

/**
 * What a race needs to survive. Food and water are meters that drain; see {@link Need}. Air uses the game's own
 * breath; see {@link Breath}. Both come from a player's genes, so needs differ by race.
 */
public interface NeedsApi {

    /**
     * Registers a need on an energy; a second need on the same energy replaces the first. Register the energy
     * itself with {@link EnergiesApi#register} and no regeneration of its own.
     *
     * @param need the need
     */
    default void register(Need need) {
        register(HelixCoreApi.UNNAMED_MOD, 0, need);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param need what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Need need);

    /**
     * Registers what a body must find in the air to breathe it. Where the air does not fit, the game's own breath
     * bar drains as it does under water. A second requirement with the same id replaces the first.
     *
     * @param breath the requirement
     */
    default void register(Breath breath) {
        register(HelixCoreApi.UNNAMED_MOD, 0, breath);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param breath what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Breath breath);

    /**
     * Registers something that harms a body while it is exposed to it, such as sunlight. A second weakness with
     * the same id replaces the first.
     *
     * @param weakness the weakness
     */
    default void register(Weakness weakness) {
        register(HelixCoreApi.UNNAMED_MOD, 0, weakness);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param weakness what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Weakness weakness);

    /**
     * Registers what a danger of a place gives the players with a trait. A second entry for the same trait and danger
     * replaces the first.
     *
     * @param stronger who, in which danger, and what
     */
    default void register(Stronger stronger) {
        register(HelixCoreApi.UNNAMED_MOD, 0, stronger);
    }

    /**
     * The same, saying which mod registers it.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param stronger what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Stronger stronger);

    /**
     * How a player stands up to a danger now, from their traits. Answered from memory, on any thread.
     *
     * @param player the player
     * @param danger the danger's id
     * @return empty if nothing about the player says anything about this danger
     */
    Optional<Rating> rating(PlayerId player, String danger);

    /**
     * Says that a danger reaches a player now. A mod with dangers calls it each second; the bonuses of
     * {@link Stronger} end about two seconds after the last call.
     *
     * @param player the player
     * @param danger the danger's id
     * @param strength from 0 to 1
     */
    void exposed(PlayerId player, String danger, double strength);

    /**
     * Says what there is to breathe in a zone of the world. Everywhere else the air is {@link Air#EARTH}. Under
     * water the game decides, as it always did.
     *
     * @param zone the zone's number
     * @param air its air
     */
    void air(int zone, Air air);
}
