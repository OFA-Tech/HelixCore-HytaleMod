package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;

/** Puts a player's summons in the world and takes them out. */
public interface Summoner {

    /**
     * Spawns one creature next to its owner, on the owner's side.
     *
     * @param owner the player it belongs to
     * @param summonId the kind of summon, to count it under
     * @param role the game's NPC role to spawn
     * @return whether it was spawned; {@code false} for a role the game does not have or an owner not in a world
     */
    boolean spawn(PlayerId owner, String summonId, String role);

    /**
     * @param owner a player
     * @param summonId a kind of summon
     * @return how many of that kind the player has out and alive
     */
    int active(PlayerId owner, String summonId);

    /** Takes every summon of a player out of the world. */
    void dismiss(PlayerId owner);
}
