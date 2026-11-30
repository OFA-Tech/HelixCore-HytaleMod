package net.ofatech.helixcore.domain.model.power;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.action.Action;

/**
 * A bar that fills from what a player does, not from time: rage from hits given and taken, corruption from
 * kills, a signature gauge from landing techniques. It is an energy (so it shows as a bar and abilities can cost
 * it) with rules for what fills it, how it drains when the player is idle, and what happens as it rises.
 *
 * <p>Register its energy with no regeneration and starting empty. Who has the meter is who has the energy.
 *
 * @param energy the id of the energy that is the bar
 * @param gains how much each signal adds every time it fires for the player, such as {@code hit} or
 *     {@code kill}; negative takes away
 * @param decayPerSecond how much drains every second once the player has gained nothing for a while
 * @param decayAfter how long without a gain before it starts to drain
 * @param thresholds what happens as the bar rises past each mark
 */
public record Meter(
        String energy,
        Map<String, Double> gains,
        double decayPerSecond,
        Duration decayAfter,
        List<Threshold> thresholds) {

    /**
     * A mark on the bar.
     *
     * @param at the part of the bar it is at, from 0 to 1; 1 is full
     * @param notice what the player is told when the bar reaches it; empty for nothing
     * @param onReach what happens to the player once, each time the bar rises to it: a forced transformation,
     *     a burst
     * @param whileAbove what the player carries for as long as the bar is at or above it
     */
    public record Threshold(double at, String notice, List<Action> onReach, List<Contribution> whileAbove) {

        public Threshold {
            Guard.notNull(notice, "notice");
            onReach = List.copyOf(Guard.notNull(onReach, "onReach"));
            whileAbove = List.copyOf(Guard.notNull(whileAbove, "whileAbove"));
            if (at < 0 || at > 1) {
                throw new DomainException("A threshold is a part of the bar from 0 to 1");
            }
        }
    }

    public Meter {
        Guard.notBlank(energy, "energy");
        Guard.notNull(decayAfter, "decayAfter");
        gains = Map.copyOf(Guard.notNull(gains, "gains"));
        thresholds = List.copyOf(Guard.notNull(thresholds, "thresholds"));
        if (decayPerSecond < 0) {
            throw new DomainException("The meter " + energy + " cannot drain by less than nothing");
        }
    }
}
