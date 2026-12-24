package net.ofatech.helixcore.domain.model.creature;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.action.Action;

/**
 * What everyone who fought in an encounter gets.
 *
 * @param id the name the encounter's {@code HelixReward} action gives
 * @param actions run for each player who is paid
 * @param cooldown how long before the same player can be paid for this name again; zero for no wait
 */
public record EncounterReward(String id, List<Action> actions, Duration cooldown) {

    public static final Duration DEFAULT_COOLDOWN = Duration.ofHours(20);

    public EncounterReward {
        Guard.notNull(id, "id");
        Guard.notNull(cooldown, "cooldown");
        actions = List.copyOf(actions);
        if (id.isBlank()) {
            throw new IllegalArgumentException("An encounter reward needs an id");
        }
        if (cooldown.isNegative()) {
            throw new IllegalArgumentException("The cooldown of " + id + " must not be negative");
        }
    }

    /**
     * When a player was last paid.
     *
     * @param paid milliseconds since 1970, by reward name in lower case
     */
    public record State(Map<String, Long> paid) {

        public static final State EMPTY = new State(Map.of());

        public State {
            paid = paid == null ? Map.of() : Map.copyOf(paid);
        }
    }
}
