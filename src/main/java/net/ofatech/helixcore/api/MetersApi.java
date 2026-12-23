package net.ofatech.helixcore.api;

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
    void register(Meter meter);
}
