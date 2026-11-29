package net.ofatech.helixcore.domain.model.progress;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A value a player's deeds move up and down, such as karma, honour or a faction's regard. It starts at zero and
 * stays between two ends. Skill tree nodes can ask for a range of it, which is how a good path and an evil path
 * unlock different powers.
 *
 * @param id unique id, for example {@code mymod:karma}
 * @param name the name players see
 * @param min the lowest it can go; zero or less
 * @param max the highest it can go; zero or more
 * @param ranks names for ranges of it, such as "Hero" from 50 up; may be empty
 */
public record Standing(String id, String name, double min, double max, List<Rank> ranks) {

    /**
     * A named range.
     *
     * @param name the name players see
     * @param from the least value in the range
     * @param to the greatest value in the range
     */
    public record Rank(String name, double from, double to) {

        public Rank {
            Guard.notBlank(name, "name");
        }
    }

    /**
     * What is saved about one player's standings.
     *
     * @param values each standing the player has moved, by id
     */
    public record State(Map<String, Double> values) {

        public static final State EMPTY = new State(Map.of());

        public State {
            values = values == null ? Map.of() : Map.copyOf(values);
        }

        public State with(String standingId, double value) {
            Map<String, Double> next = new HashMap<>(values);
            next.put(standingId, value);
            return new State(next);
        }
    }

    public Standing {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        ranks = List.copyOf(Guard.notNull(ranks, "ranks"));
        if (min > 0 || max < 0) {
            throw new DomainException("Standing " + id + " must have zero between its ends");
        }
    }

    /**
     * @param value a value
     * @return it, kept between the two ends
     */
    public double clamp(double value) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * @param value a value
     * @return the first rank whose range holds it
     */
    public Optional<Rank> rank(double value) {
        return ranks.stream()
                .filter(rank -> value >= rank.from() && value <= rank.to())
                .findFirst();
    }
}
