package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;

/** What players spend on abilities: the game's Mana and, later, custom energies. */
public interface Energy {

    /**
     * @param player the player
     * @param resource the energy's id, for example {@code mana}
     * @return how much the player has; zero if they do not have this energy at all
     */
    double available(PlayerId player, String resource);

    /**
     * Takes energy from a player; never below zero. It may land a moment later, on the player's world, and nobody
     * waits for it; {@link #available} asked from another thread sees it.
     *
     * @param player the player
     * @param resource the energy's id
     * @param amount how much to take
     */
    void spend(PlayerId player, String resource, double amount);
}
