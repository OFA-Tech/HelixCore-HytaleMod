package net.ofatech.helixcore.domain.model.ability;

import java.util.Optional;

/**
 * An allowed use of an ability.
 *
 * @param instance the player's state after the use
 * @param kind what the press did
 * @param spent the energy to take from the player, if any
 * @param charged how many seconds a charged ability was charged for; zero for the others
 * @param tier the tier of its charge that was reached, from 0; zero for the others
 */
public record AbilityUse(AbilityInstance instance, Kind kind, Optional<Cost> spent, double charged, int tier) {

    /** What a key press did. */
    public enum Kind {
        PRESSED,
        TOGGLED_ON,
        TOGGLED_OFF,
        /** The first press of a charged ability: it is gathering now, and nothing is spent yet. */
        CHARGING,
        /** The second press of a charged ability: it is let go, at the tier its charge reached. */
        RELEASED
    }

    /** A use that was not charged. */
    public AbilityUse(AbilityInstance instance, Kind kind, Optional<Cost> spent) {
        this(instance, kind, spent, 0, 0);
    }
}
