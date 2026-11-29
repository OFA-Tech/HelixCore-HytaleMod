package net.ofatech.helixcore.domain.model.combo;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Finds the combo a player's newest input completed. Pure: it reads no clock or store. */
public final class ComboMatcher {

    private ComboMatcher() {}

    /**
     * Adds an input to a player's buffer.
     *
     * @param buffer the inputs so far, oldest first
     * @param input the new input
     * @param max how many inputs to keep
     * @return a new buffer ending with {@code input}, holding at most {@code max} inputs
     */
    public static List<InputRecord> remember(List<InputRecord> buffer, InputRecord input, int max) {
        List<InputRecord> next = new ArrayList<>(buffer);
        next.add(input);
        return List.copyOf(next.subList(Math.max(0, next.size() - max), next.size()));
    }

    /**
     * Finds the combo completed by the newest input: its steps are the last inputs, in order, each in time.
     *
     * @param buffer the player's inputs, oldest first
     * @param combos the combos the player can do
     * @return the completed combo with the most steps (the first of {@code combos} on a tie), or empty
     */
    public static Optional<ComboMatch> match(List<InputRecord> buffer, Collection<Combo> combos) {
        Optional<ComboMatch> best = Optional.empty();
        for (Combo combo : combos) {
            boolean longer = best.map(match ->
                            combo.steps().size() > match.combo().steps().size())
                    .orElse(true);
            if (longer) {
                Optional<ComboMatch> match = complete(buffer, combo);
                if (match.isPresent()) {
                    best = match;
                }
            }
        }
        return best;
    }

    /**
     * Tells whether a completed combo is also the start of a longer one, so the player may still be going for it.
     *
     * @param completed the combo that was just completed
     * @param combos the combos the player can do
     * @return whether a longer combo begins with the same inputs
     */
    public static boolean extendable(Combo completed, Collection<Combo> combos) {
        List<String> inputs = inputs(completed);
        return combos.stream()
                .anyMatch(combo -> combo.steps().size() > inputs.size()
                        && inputs(combo).subList(0, inputs.size()).equals(inputs));
    }

    private static List<String> inputs(Combo combo) {
        return combo.steps().stream().map(ComboStep::input).toList();
    }

    private static Optional<ComboMatch> complete(List<InputRecord> buffer, Combo combo) {
        List<ComboStep> steps = combo.steps();
        int first = buffer.size() - steps.size();
        if (first < 0) {
            return Optional.empty();
        }
        boolean timed = false;
        boolean perfect = true;
        for (int index = 0; index < steps.size(); index++) {
            ComboStep step = steps.get(index);
            InputRecord input = buffer.get(first + index);
            if (!step.input().equals(input.input())) {
                return Optional.empty();
            }
            if (index == 0) {
                continue;
            }
            Duration gap = Duration.between(buffer.get(first + index - 1).at(), input.at());
            if (gap.compareTo(step.maxGap()) > 0) {
                return Optional.empty();
            }
            if (step.perfect().isPresent()) {
                timed = true;
                perfect &= step.perfect().get().contains(gap);
            }
        }
        return Optional.of(new ComboMatch(combo, timed && perfect));
    }
}
