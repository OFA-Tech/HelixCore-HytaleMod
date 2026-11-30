package net.ofatech.helixcore.api;

import net.ofatech.helixcore.domain.model.need.Air;
import net.ofatech.helixcore.domain.model.need.Breath;
import net.ofatech.helixcore.domain.model.need.Need;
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
    void register(Need need);

    /**
     * Registers what a body must find in the air to breathe it. Where the air does not fit, the game's own breath
     * bar drains as it does under water. A second requirement with the same id replaces the first.
     *
     * @param breath the requirement
     */
    void register(Breath breath);

    /**
     * Registers something that harms a body while it is exposed to it, such as sunlight. A second weakness with
     * the same id replaces the first.
     *
     * @param weakness the weakness
     */
    void register(Weakness weakness);

    /**
     * Says what there is to breathe in a zone of the world. Everywhere else the air is {@link Air#EARTH}. Under
     * water the game decides, as it always did.
     *
     * @param zone the zone's number
     * @param air its air
     */
    void air(int zone, Air air);
}
