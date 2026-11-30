package net.ofatech.helixcore.api;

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
    void register(Weapon weapon);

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
}
