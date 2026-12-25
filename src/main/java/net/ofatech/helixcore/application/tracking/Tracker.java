package net.ofatech.helixcore.application.tracking;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.ports.StateStore;

/**
 * The goal each player keeps on screen. {@link #tick} follows it, so that whatever changes it (a count, a claim, a
 * pack taken away, a contract ending) reaches the box without each of those having to say so.
 */
public final class Tracker {

    private final Goals goals;
    private final GoalBox box;
    private final StateStore<TrackedGoal> saved;
    private final BiConsumer<String, Throwable> errors;
    // What we have in each box since the server started; empty once we know there is nothing.
    private final Map<PlayerId, String> shown = new HashMap<>();

    public Tracker(Goals goals, GoalBox box, StateStore<TrackedGoal> saved, BiConsumer<String, Throwable> errors) {
        this.goals = goals;
        this.box = box;
        this.saved = saved;
        this.errors = errors;
    }

    public Goals goals() {
        return goals;
    }

    /** The player's own press. */
    public synchronized String press(PlayerId player, String goalId) {
        Optional<Goal> goal = goals.find(player, goalId);
        if (goal.isEmpty()) {
            return gone(player);
        }
        String title = goal.get().title();
        try {
            box.show(player, goal.get());
        } catch (RuntimeException | LinkageError e) {
            errors.accept("ControlCore refused to track " + goalId, e);
            return Refusals.said(
                    player,
                    Text.key("helixcore.goal.refused", "{name} could not be put on your screen.")
                            .with("name", title));
        }
        shown.put(player, goalId);
        saved.save(player, new TrackedGoal(goalId));
        return Refusals.said(
                player,
                Text.key("helixcore.goal.tracked", "{name} is on your screen. The Home tab stops it.")
                        .with("name", title));
    }

    /** For the command: a goal by its id, a quest's id, or its name. */
    public String command(PlayerId player, String wanted) {
        List<Goal> mine = goals.of(player);
        List<Goal> found = mine.stream()
                .filter(goal -> goal.id().equals(wanted) || goal.id().equals(Goals.QUEST + wanted))
                .toList();
        if (found.isEmpty()) {
            found = mine.stream()
                    .filter(goal -> goal.title().equalsIgnoreCase(wanted))
                    .toList();
        }
        if (found.size() > 1) {
            return Refusals.said(
                    player,
                    Text.key("helixcore.goal.several", "More than one is called {name}. Use an id instead: {ids}.")
                            .with(
                                    "name",
                                    wanted,
                                    "ids",
                                    found.stream().map(Goal::id).collect(Collectors.joining(", "))));
        }
        return found.isEmpty() ? gone(player) : press(player, found.get(0).id());
    }

    /** What the command can be given: names, and ids where two have the same name. */
    public List<String> names(PlayerId player) {
        List<Goal> mine = goals.of(player);
        Map<String, Long> times = mine.stream().collect(Collectors.groupingBy(Goal::title, Collectors.counting()));
        return mine.stream()
                .map(goal -> times.get(goal.title()) > 1 ? goal.id() : goal.title())
                .toList();
    }

    /** The goal of ours that is on the player's screen. */
    public synchronized Optional<String> tracking(PlayerId player) {
        String goal = shown.getOrDefault(player, "");
        return goal.isEmpty() || !box.holds(player) ? Optional.empty() : Optional.of(goal);
    }

    /** Once a second, for those online. */
    public synchronized void tick(Collection<PlayerId> online) {
        for (PlayerId player : online) {
            try {
                follow(player);
            } catch (RuntimeException | LinkageError e) {
                errors.accept("Could not follow the tracked goal of player " + player.value(), e);
                shown.put(player, "");
            }
        }
    }

    private void follow(PlayerId player) {
        String goalId = shown.get(player);
        if (goalId == null) {
            // Not seen since the server started, which empties ControlCore's box: put back what they chose.
            String chosen = saved.load(player).goal();
            shown.put(player, chosen);
            if (chosen.isEmpty()) {
                return;
            }
            if (box.taken(player) && !box.holds(player)) {
                drop(player);
            } else {
                goals.find(player, chosen).ifPresentOrElse(goal -> box.show(player, goal), () -> drop(player));
            }
        } else if (!goalId.isEmpty()) {
            if (!box.holds(player)) {
                // Turned off by the player, or replaced by another mod's: either way they no longer want ours.
                drop(player);
            } else {
                goals.find(player, goalId).ifPresentOrElse(goal -> box.update(player, goal), () -> {
                    box.end(player);
                    drop(player);
                });
            }
        }
    }

    private void drop(PlayerId player) {
        shown.put(player, "");
        saved.save(player, TrackedGoal.NONE);
    }

    private String gone(PlayerId player) {
        return Refusals.said(player, Text.key("helixcore.goal.gone", "There is nothing like that to track."));
    }
}
