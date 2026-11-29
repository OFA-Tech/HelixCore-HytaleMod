package net.ofatech.helixcore.domain.model.progress;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * One option of a group a player holds one of at a time: a class among classes, a title among titles, a job among
 * jobs. Options are unlocked, then chosen; the chosen one of each group gives what it gives.
 *
 * @param group the group, for example {@code class} or {@code title}
 * @param id unique id, for example {@code mymod:necromancer}
 * @param name the name players see
 * @param open whether every player may choose it without unlocking it first
 * @param gives what the player has while it is their choice in its group
 */
public record Choice(String group, String id, String name, boolean open, List<Contribution> gives) {

    /**
     * What is saved about one player's choices.
     *
     * @param unlocked the ids of the options they unlocked
     * @param active the id of the option they chose in each group, by group
     */
    public record State(Set<String> unlocked, Map<String, String> active) {

        public static final State EMPTY = new State(Set.of(), Map.of());

        public State {
            // Gson leaves missing fields null.
            unlocked = unlocked == null ? Set.of() : Set.copyOf(unlocked);
            active = active == null ? Map.of() : Map.copyOf(active);
        }

        public State withUnlocked(String choiceId) {
            Set<String> next = new HashSet<>(unlocked);
            next.add(choiceId);
            return new State(next, active);
        }

        /**
         * @param group a group
         * @param choiceId the option chosen in it, or {@code null} for none
         */
        public State withActive(String group, String choiceId) {
            Map<String, String> next = new HashMap<>(active);
            if (choiceId == null) {
                next.remove(group);
            } else {
                next.put(group, choiceId);
            }
            return new State(unlocked, next);
        }
    }

    public Choice {
        Guard.notBlank(group, "group");
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        gives = List.copyOf(Guard.notNull(gives, "gives"));
    }
}
