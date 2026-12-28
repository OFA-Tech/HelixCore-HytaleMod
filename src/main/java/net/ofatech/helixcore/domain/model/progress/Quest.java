package net.ofatech.helixcore.domain.model.progress;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * Something to accomplish: tasks counted by signals, and a reward claimed once they are all done.
 *
 * @param id unique id, for example {@code mymod:first-hunt}
 * @param name the name players see
 * @param tasks what must happen; a quest needs at least one
 * @param skillPoints skill points paid when claimed
 * @param gives what the player has for good once claimed, also after a repeating quest starts over
 * @param requires ids of the quests whose reward must be claimed before this one can be started
 * @param needs what the player must be to start it
 */
public record Quest(
        String id,
        String name,
        List<Task> tasks,
        int skillPoints,
        List<Contribution> gives,
        List<String> requires,
        List<Requirement> needs) {

    /** A quest that only waits for other quests. */
    public Quest(
            String id,
            String name,
            List<Task> tasks,
            int skillPoints,
            List<Contribution> gives,
            List<String> requires) {
        this(id, name, tasks, skillPoints, gives, requires, List.of());
    }

    /** A quest anyone can start. */
    public Quest(String id, String name, List<Task> tasks, int skillPoints, List<Contribution> gives) {
        this(id, name, tasks, skillPoints, gives, List.of());
    }

    /**
     * One thing that must happen a number of times.
     *
     * @param signal the signal that counts, for example {@code ability:mymod:bite} or a mod's own {@code mymod:fed}
     * @param target how many times
     */
    public record Task(String signal, int target) {

        public Task {
            Guard.notBlank(signal, "signal");
            if (target < 1) {
                throw new DomainException("A task needs a target of at least 1");
            }
        }
    }

    /**
     * What is saved about one player's quests.
     *
     * @param progress the count of each task of each started quest, by quest id then signal
     * @param claimed the quests whose reward was claimed
     * @param earned the repeating quests claimed in a period that is over, whose gifts the player keeps
     */
    public record State(Map<String, Map<String, Integer>> progress, Set<String> claimed, Set<String> earned) {

        public static final State EMPTY = new State(Map.of(), Set.of());

        public State(Map<String, Map<String, Integer>> progress, Set<String> claimed) {
            this(progress, claimed, Set.of());
        }

        public State {
            progress = progress == null ? Map.of() : Map.copyOf(progress);
            claimed = claimed == null ? Set.of() : Set.copyOf(claimed);
            earned = earned == null ? Set.of() : Set.copyOf(earned);
        }
    }

    public Quest {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        tasks = List.copyOf(Guard.notNull(tasks, "tasks"));
        gives = List.copyOf(Guard.notNull(gives, "gives"));
        requires = Guard.notNull(requires, "requires").stream().distinct().toList();
        needs = List.copyOf(Guard.notNull(needs, "needs"));
        if (tasks.isEmpty() || skillPoints < 0) {
            throw new DomainException("Quest " + id + " needs a task and cannot pay negative skill points");
        }
        if (tasks.stream().map(Task::signal).distinct().count() != tasks.size()) {
            throw new DomainException("Quest " + id + " has two tasks on the same signal");
        }
    }

    /** Whether a started quest has every task done. */
    public boolean done(State state) {
        Map<String, Integer> counts = state.progress().get(id);
        return counts != null
                && tasks.stream().allMatch(task -> counts.getOrDefault(task.signal(), 0) >= task.target());
    }

    /**
     * @param state a player's quests
     * @return their quests with this one started over: its counts at zero and no longer claimed
     */
    public State reset(State state) {
        State released = released(state);
        return started(released);
    }

    /**
     * @param state a player's quests
     * @return their quests with this one as if never started; a claim they had is remembered as earned
     */
    public State released(State state) {
        Set<String> claimed = new HashSet<>(state.claimed());
        Set<String> earned = new HashSet<>(state.earned());
        if (claimed.remove(id)) {
            earned.add(id);
        }
        Map<String, Map<String, Integer>> progress = new HashMap<>(state.progress());
        progress.remove(id);
        return new State(progress, claimed, earned);
    }

    /**
     * Counts a signal toward this quest. Pure. Counts never pass a task's target and never go down.
     *
     * @param state the player's quests
     * @param signal the signal that happened
     * @param amount how many times
     * @return the player's quests afterwards; unchanged if the quest is not started, is claimed or has no such task
     */
    public State count(State state, String signal, int amount) {
        Map<String, Integer> counts = state.progress().get(id);
        if (counts == null || amount < 1 || state.claimed().contains(id)) {
            return state;
        }
        for (Task task : tasks) {
            int before = counts.getOrDefault(task.signal(), 0);
            if (task.signal().equals(signal) && before < task.target()) {
                Map<String, Integer> nextCounts = new HashMap<>(counts);
                nextCounts.put(signal, (int) Math.min(task.target(), (long) before + amount));
                Map<String, Map<String, Integer>> next = new HashMap<>(state.progress());
                next.put(id, Map.copyOf(nextCounts));
                return new State(next, state.claimed(), state.earned());
            }
        }
        return state;
    }

    public State started(State state) {
        if (state.progress().containsKey(id) || state.claimed().contains(id)) {
            return state;
        }
        Map<String, Map<String, Integer>> next = new HashMap<>(state.progress());
        next.put(id, Map.of());
        return new State(next, state.claimed(), state.earned());
    }

    public State claimed(State state) {
        Set<String> next = new HashSet<>(state.claimed());
        next.add(id);
        return new State(state.progress(), next, state.earned());
    }
}
