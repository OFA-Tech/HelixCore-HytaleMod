package net.ofatech.helixcore.domain.model.ability;

import java.time.Instant;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * One player's state of one ability.
 *
 * @param mastery how practised the player is, from zero to the ability's maximum
 * @param cooldownUntil the ability cannot be used before this moment
 * @param toggled whether a toggle ability is on
 * @param mode the mode the player chose for it; empty until they choose, which means the ability's first mode
 * @param usesDay the day, counted from 1970, that {@code uses} belongs to
 * @param uses how often it was used on that day; only counted for abilities with a daily limit
 */
public record AbilityInstance(
        double mastery, Instant cooldownUntil, boolean toggled, String mode, long usesDay, int uses) {

    /** The state of an ability a player has never used. */
    public static final AbilityInstance FRESH = new AbilityInstance(0, Instant.MIN, false);

    /** A state with no mode chosen and no uses counted. */
    public AbilityInstance(double mastery, Instant cooldownUntil, boolean toggled) {
        this(mastery, cooldownUntil, toggled, "", 0, 0);
    }

    public AbilityInstance {
        Guard.notNull(cooldownUntil, "cooldownUntil");
        mode = mode == null ? "" : mode;
    }

    public AbilityInstance withMode(String next) {
        return new AbilityInstance(mastery, cooldownUntil, toggled, next, usesDay, uses);
    }

    /**
     * @param day a day, counted from 1970
     * @return how often the ability was used on that day
     */
    public int usesOn(long day) {
        return day == usesDay ? uses : 0;
    }
}
