package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.creature.Area;

/**
 * The level range of a whole world. Get it with {@link HelixCoreApi#areas()}.
 */
public interface AreasApi {

    /**
     * @param world a world's name
     * @return the area of that world: the admin's, if one is set, otherwise the pack's, or empty for a missing name
     *     or a world without an area
     */
    Optional<Area> area(String world);

    /**
     * Sets the level range of a world, as an admin does. The admin's area wins over a pack's; removing it brings
     * the pack's back. Kept in a file of HelixCore's, so it survives a restart.
     *
     * @param world a world's name
     * @param lowest the lowest level; 1 or more
     * @param highest the highest level; not below the lowest
     * @return {@code Areas.BadWorld} for a null or blank name, {@code Areas.BadLowest} when the lowest is below 1,
     *     {@code Areas.LowestAboveHighest} when it is above the highest, {@code Areas.NotSaved} when it could not be kept
     */
    Result<Void> setArea(String world, int lowest, int highest);

    /**
     * Removes the admin's area of a world, so a pack's one, if there is one, applies again.
     *
     * @param world a world's name
     * @return {@code Areas.BadWorld} for a null or blank name, {@code Areas.NotSaved} when it could not be kept
     */
    Result<Void> removeArea(String world);

    /**
     * @param world a world's name
     * @return the effective list of hunter roles, empty for a null or blank name or when the pack has not opted in
     */
    List<String> hunterRoles(String world);

    /**
     * Replaces the hunter list until restart or until a pack redefines the area. Only pack-listed roles can be
     * used. An empty list turns off visits there.
     *
     * @param world a world's name
     * @param roles the pack-listed roles to allow
     * @return {@code Areas.BadWorld} for a null or blank name, {@code Areas.HunterRolesNotInPack} when the world or a
     *     role was not opted in by its pack, or the list or an entry in it is null
     */
    Result<Void> setHunterRoles(String world, List<String> roles);

    /** @return the writable server setting for how many levels above the area's maximum count as strong */
    Setting<Integer> hunterLevelMargin();

    /** @return the writable server setting for the minimum minutes between attempts for one player */
    Setting<Integer> hunterCooldownMinutes();
}
