package net.ofatech.helixcore.domain.model.ability;

import java.util.Optional;

/**
 * An allowed use of an ability.
 *
 * @param instance the player's state after the use
 * @param kind what the press did
 * @param spent the energy to take from the player, if any
 */
public record AbilityUse(AbilityInstance instance, Kind kind, Optional<Cost> spent) {

    /** What a key press did. */
    public enum Kind {
        PRESSED,
        TOGGLED_ON,
        TOGGLED_OFF
    }
}
