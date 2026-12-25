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
     * Takes energy from a player, or none at all: the check and the taking are one step, so never below zero. What is
     * paid for is given only after a yes.
     *
     * @param player the player
     * @param resource the energy's id
     * @param amount how much to take; a negative amount gives it back
     * @return whether it was taken; after a no it is never taken later
     */
    boolean spend(PlayerId player, String resource, double amount);
}
