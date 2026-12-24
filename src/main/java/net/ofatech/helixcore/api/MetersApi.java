package net.ofatech.helixcore.api;

import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.helixcore.domain.model.power.Meter;

/**
 * Bars that fill from what a player does: rage, corruption, a signature gauge. See {@link Meter}. HelixCore fires
 * the signals {@code hit} (the player hurt something), {@code hurt} (a creature or player hurt the player) and
 * {@code kill}, next to the ones abilities, combos and quests fire.
 */
public interface MetersApi {

    /**
     * Registers a meter on an energy; a second meter on the same energy replaces the first. Register the energy
     * itself with {@link EnergiesApi#register}, with no regeneration and starting empty.
     *
     * @param meter the meter
     */
    default void register(Meter meter) {
        register(HelixCoreApi.UNNAMED_MOD, 0, meter);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param meter what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Meter meter);
}
