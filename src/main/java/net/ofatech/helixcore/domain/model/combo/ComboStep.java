package net.ofatech.helixcore.domain.model.combo;

import java.time.Duration;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * One input of a combo.
 *
 * @param input what the player does, usually an ability's id
 * @param maxGap the longest time allowed since the previous step; ignored for a combo's first step
 * @param perfect the part of that time that counts as perfect timing, if this step is timed
 */
public record ComboStep(String input, Duration maxGap, Optional<Window> perfect) {

    /**
     * A span of time since the previous step, both ends included.
     *
     * @param from the earliest moment
     * @param to the latest moment
     */
    public record Window(Duration from, Duration to) {

        public Window {
            Guard.notNull(from, "from");
            Guard.notNull(to, "to");
            if (from.isNegative() || to.compareTo(from) < 0) {
                throw new DomainException("A perfect window must run forward from zero or later");
            }
        }

        boolean contains(Duration gap) {
            return gap.compareTo(from) >= 0 && gap.compareTo(to) <= 0;
        }
    }

    public ComboStep {
        Guard.notBlank(input, "input");
        Guard.notNull(maxGap, "maxGap");
        Guard.notNull(perfect, "perfect");
        if (maxGap.isNegative() || maxGap.isZero()) {
            throw new DomainException("A combo step needs a gap longer than zero");
        }
    }

    public static ComboStep of(String input, Duration maxGap) {
        return new ComboStep(input, maxGap, Optional.empty());
    }

    /**
     * Makes the step timed: landing it inside the window counts as perfect.
     *
     * @param from the earliest perfect moment since the previous step
     * @param to the latest perfect moment since the previous step
     * @return a copy with the window
     */
    public ComboStep perfectBetween(Duration from, Duration to) {
        return new ComboStep(input, maxGap, Optional.of(new Window(from, to)));
    }
}
