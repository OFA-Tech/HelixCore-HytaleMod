package net.ofatech.helixcore.api;

import java.time.Duration;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.need.Aging;

/**
 * Things that grow older: what a player is (a vampire of three hundred days), what is bonded to them, and the
 * items they keep. See {@link Aging}. HelixCore fires the signal {@code aged:<id>:<stage name>} when an age
 * reaches a stage.
 */
public interface AgingApi {

    /**
     * Registers an age; one with the same id replaces the first. It runs for a player while they have the
     * trait of that id above zero.
     *
     * @param aging the age
     */
    default void register(Aging aging) {
        register(HelixCoreApi.UNNAMED_MOD, 0, aging);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param aging what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Aging aging);

    /**
     * Registers an item that turns into another with time.
     *
     * @param aging the item, what it becomes and how long it takes
     */
    default void register(Aging.OfItem aging) {
        register(HelixCoreApi.UNNAMED_MOD, 0, aging);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param aging what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Aging.OfItem aging);

    /**
     * @return a player's age in days; zero for one that has not begun
     */
    long age(PlayerId player, String agingId);

    /**
     * Makes a player's age older or younger: an elder's blood, a draught of youth. An age that has not begun
     * is not changed.
     *
     * @param days how many days to add; negative to take them away
     */
    void add(PlayerId player, String agingId, long days);

    /**
     * The length of a year in that age's own days: the admin's value, if one is set, otherwise the pack's.
     * Empty when neither says how long a year is. A change applies at once to players who have the age.
     *
     * @param agingId the age
     * @return {@code Aging.BadAge} for a null or blank id
     */
    Result<Optional<Duration>> yearDays(String agingId);

    /**
     * Sets how long a year is in that age's own days. Kept in a file of HelixCore's; the pack is not written.
     * The age must already say how long a year is; an admin cannot give years to an age that has none.
     *
     * @param agingId the age
     * @param days one year's length in that age's days; 1 or more
     * @return {@code Aging.BadAge} for a null or blank id, {@code Aging.NoSuchAge} for an age no pack has, {@code Aging.NotAYear} when the age has no yearDays,
     *     {@code Aging.BadDays} when days is below 1, {@code Aging.NotSaved} when it could not be kept
     */
    Result<Void> setYearDays(String agingId, long days);

    /**
     * Goes back to what the pack says. Works even when the pack with that age is no longer loaded.
     *
     * @param agingId the age
     * @return {@code Aging.BadAge} for a null or blank id, {@code Aging.NoSuchAge} for an age no pack has, {@code Aging.NotAYear} when the age has no yearDays
     */
    Result<Void> clearYearDays(String agingId);

    /**
     * The gain per whole year and the cap of one trait of that age: the admin's values, if set, otherwise the
     * pack's. A trait with no per-year growth is refused.
     *
     * @param agingId the age
     * @param traitId the trait
     * @return {@code Aging.BadAge} for a null or blank id, {@code Aging.NoSuchAge} for an age no pack has, {@code Aging.NoSuchTrait} when the age has no
     *     per-year growth for that trait
     */
    Result<Optional<YearGain>> yearGain(String agingId, String traitId);

    /**
     * Sets what one trait gains per whole year and the most it ever adds. Kept in a file of HelixCore's; the
     * pack is not written. The age must already have per-year growth for that trait; an admin cannot add a
     * trait to an age. A change applies at once to players who have the age.
     *
     * @param agingId the age
     * @param traitId the trait
     * @param gain what each whole year adds
     * @param cap the most it ever adds; on the same side of zero as the gain
     * @return {@code Aging.BadAge} for a null or blank age id, {@code Aging.NoSuchAge} for an age no pack has, {@code Aging.NoSuchTrait} when the age has no
     *     per-year growth for that trait, {@code Aging.BadGain} when the gain is not a number,
     *     {@code Aging.BadCap} when the cap is on the wrong side of zero or not a number, {@code Aging.NotSaved} when it could
     *     not be kept
     */
    Result<Void> setYearGain(String agingId, String traitId, double gain, double cap);

    /**
     * Goes back to what the pack says for one trait's gain and cap. Works even when the pack with that age or
     * trait is no longer loaded.
     *
     * @param agingId the age
     * @param traitId the trait
     * @return {@code Aging.BadAge} for a null or blank id, {@code Aging.NoSuchAge} for an age no pack has, {@code Aging.NoSuchTrait} when the age has no
     *     per-year growth for that trait
     */
    Result<Void> clearYearGain(String agingId, String traitId);

    /**
     * What one trait gains per whole year and the most it ever adds.
     *
     * @param gain what each whole year adds
     * @param cap the most it ever adds
     */
    record YearGain(double gain, double cap) {

        public YearGain {
            if (!Double.isFinite(gain) || !Double.isFinite(cap)) {
                throw new IllegalArgumentException("gain and cap must be numbers");
            }
        }
    }
}
