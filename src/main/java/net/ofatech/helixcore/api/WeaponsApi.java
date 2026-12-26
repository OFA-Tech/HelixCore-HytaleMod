package net.ofatech.helixcore.api;

import java.util.Collection;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.item.Weapon;

/**
 * Weapons that grow with their wielder and are released into stronger states; see {@link Weapon}. A weapon gains
 * experience from signals while it is wielded, unlocks its stages for good, and is released into an unlocked
 * stage for as long as the wielder can keep it there.
 */
public interface WeaponsApi {

    /**
     * Registers a weapon; one with the same id replaces it.
     *
     * @param weapon the weapon
     */
    default void register(Weapon weapon) {
        register(HelixCoreApi.UNNAMED_MOD, 0, weapon);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param weapon what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Weapon weapon);

    /**
     * Unlocks the next stage of a player's weapon, for good.
     *
     * @param player the player
     * @param weaponId the weapon
     * @return the stage that is now unlocked, or {@code Weapons.Unknown}, {@code Weapons.Complete} or
     *     {@code Weapons.NotReady} with what is missing
     */
    Result<Weapon.Stage> evolve(PlayerId player, String weaponId);

    /**
     * Releases a weapon one stage further, into a stage the player has unlocked.
     *
     * @param player the player
     * @param weaponId the weapon
     * @return the stage it is in now, or {@code Weapons.Unknown}, {@code Weapons.NotWielded} or
     *     {@code Weapons.NotUnlocked}
     */
    Result<Weapon.Stage> release(PlayerId player, String weaponId);

    /**
     * Puts a weapon back into its first stage.
     *
     * @param player the player
     * @param weaponId the weapon
     */
    void seal(PlayerId player, String weaponId);

    /**
     * @param player the player
     * @param weaponId the weapon
     * @return the number of the stage the weapon is released into right now, from 0
     */
    int released(PlayerId player, String weaponId);

    /**
     * @param player the player
     * @return the experience and unlocked stages of the player's weapons
     */
    Weapon.State of(PlayerId player);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * stages a player has not unlocked are in it.
     *
     * @return every registered weapon
     */
    Collection<Weapon> registered();

    /**
     * Gives one of a player's weapons experience, as {@code /hx-weapon-xp} does. No right is asked for.
     *
     * @param xp how much; less than zero takes away, never below zero
     * @return its experience afterwards; zero if there is no such weapon
     */
    long grow(PlayerId player, String weaponId, long xp);
}
