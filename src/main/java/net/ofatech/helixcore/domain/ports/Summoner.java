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

    /**
     * Says how one kind of summon is tied to its owner in the world.
     *
     * @param summonId the kind of summon
     * @param leash how far it may stray before it is brought back, in blocks; zero for no leash
     * @param sharedDamage the part of every hit it takes that its owner takes in its place, from 0 to 1
     */
    default void bind(String summonId, double leash, double sharedDamage) {}

    /**
     * @param owner a player
     * @param passive whether their summons stop fighting what the owner fights
     */
    default void passive(PlayerId owner, boolean passive) {}

    /** Brings every summon of a player to their side at once. */
    default void recall(PlayerId owner) {}

    /** Called every second: brings back the summons that strayed past their leash. */
    default void tick() {}

    /** Takes every summon of a player out of the world. */
    void dismiss(PlayerId owner);
}
