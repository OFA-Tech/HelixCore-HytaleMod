package net.ofatech.helixcore.domain.model.group;

import java.util.Set;

/**
 * A player who lost their main group and has not got a new one.
 *
 * @param wars the ids of the wars that must end first; empty when they are in no group and only the daily limit
 *     on changing the main group is remembered
 * @param chosenAt the second (since 1970) they last chose their main group; zero when they never did
 */
public record Waiting(Set<String> wars, long chosenAt) {

    public Waiting {
        // Gson leaves missing fields null.
        wars = wars == null ? Set.of() : Set.copyOf(wars);
    }
}
