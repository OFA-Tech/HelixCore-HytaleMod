package net.ofatech.helixcore.domain.model.need;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * Something that gets worse with time until it is cured: a venom, a curse, an infection. It goes through its
 * stages in order, each after a time since the player caught it. Curing it at any stage ends it.
 *
 * @param id unique id, for example {@code mymod:venom}
 * @param name the name players see
 * @param stages the stages, in the order they come; at least one
 */
public record Affliction(String id, String name, List<Stage> stages) {

    /**
     * One stage.
     *
     * @param name the name players see, such as {@code Sick}
     * @param after how long after catching it the stage begins; the first is usually zero
     * @param warning what the player is told when it begins; empty for nothing
     * @param carries what the player carries for as long as the stage lasts, such as negative trait bonuses
     * @param onEnter what happens to the player once, when the stage begins, such as damage
     * @param ends whether the affliction is over once this stage has begun: a last stage that kills, or one
     *     after which the body has fought it off
     */
    public record Stage(
            String name,
            Duration after,
            String warning,
            List<Contribution> carries,
            List<Action> onEnter,
            boolean ends) {

        public Stage {
            Guard.notBlank(name, "name");
            Guard.notNull(after, "after");
            Guard.notNull(warning, "warning");
            carries = List.copyOf(Guard.notNull(carries, "carries"));
            onEnter = List.copyOf(Guard.notNull(onEnter, "onEnter"));
        }
    }

    /**
     * What is saved about one player's afflictions.
     *
     * @param since when the player caught each one, in milliseconds since 1970, by affliction id
     */
    public record State(Map<String, Long> since) {

        public static final State EMPTY = new State(Map.of());

        public State {
            since = since == null ? Map.of() : Map.copyOf(since);
        }

        public State with(String afflictionId, long at) {
            Map<String, Long> next = new HashMap<>(since);
            next.put(afflictionId, at);
            return new State(next);
        }

        public State without(String afflictionId) {
            Map<String, Long> next = new HashMap<>(since);
            next.remove(afflictionId);
            return new State(next);
        }
    }

    public Affliction {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        stages = List.copyOf(Guard.notNull(stages, "stages"));
        if (stages.isEmpty()) {
            throw new DomainException("The affliction " + id + " needs at least one stage");
        }
    }

    /**
     * @param had how long the player has had it
     * @return the number of the stage they are in, from 0; empty before the first stage begins
     */
    public Optional<Integer> stageAfter(Duration had) {
        Optional<Integer> stage = Optional.empty();
        for (int index = 0; index < stages.size(); index++) {
            if (had.compareTo(stages.get(index).after()) >= 0) {
                stage = Optional.of(index);
            }
        }
        return stage;
    }
}
