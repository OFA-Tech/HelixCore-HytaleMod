package net.ofatech.helixcore.domain.model.ability;

import java.time.Instant;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * One player's state of one ability.
 *
 * @param mastery how practised the player is, from zero to the ability's maximum
 * @param cooldownUntil the ability cannot be used before this moment
 * @param toggled whether a toggle ability is on
 */
public record AbilityInstance(double mastery, Instant cooldownUntil, boolean toggled) {

    /** The state of an ability a player has never used. */
    public static final AbilityInstance FRESH = new AbilityInstance(0, Instant.MIN, false);

    public AbilityInstance {
        Guard.notNull(cooldownUntil, "cooldownUntil");
    }
}
