package net.ofatech.helixcore.domain.model.progress;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.action.Action;

/**
 * Makes a quest come back by itself, as a daily quest does: every player gets it without asking, and each period
 * it starts over. A player who had not finished it by then pays the penalty.
 *
 * @param questId the quest that repeats
 * @param period how long a player has before it starts over, counted for each player from when they first got it
 * @param penalty what happens to a player who had not finished it in time
 */
public record Routine(String questId, Duration period, List<Action> penalty) {

    /**
     * What is saved about one player's routines.
     *
     * @param started when each repeating quest last started over for them, in seconds since 1970, by quest id
     */
    public record State(Map<String, Long> started) {

        public static final State EMPTY = new State(Map.of());

        public State {
            // Gson leaves a missing field null.
            started = started == null ? Map.of() : Map.copyOf(started);
        }

        public State with(String questId, long second) {
            Map<String, Long> next = new HashMap<>(started);
            next.put(questId, second);
            return new State(next);
        }
    }

    public Routine {
        Guard.notBlank(questId, "questId");
        Guard.notNull(period, "period");
        penalty = List.copyOf(Guard.notNull(penalty, "penalty"));
        if (period.isNegative() || period.isZero()) {
            throw new DomainException("The routine of " + questId + " needs a period above zero");
        }
    }
}
