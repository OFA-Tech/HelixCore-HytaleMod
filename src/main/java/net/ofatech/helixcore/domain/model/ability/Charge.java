package net.ofatech.helixcore.domain.model.ability;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * How an ability is charged. The server is not told when a key is let go, so a charge is two presses: the first
 * starts it, the second releases it, and the time between them decides the tier.
 *
 * @param tiers the tiers, the weakest first; each is reached after a time and multiplies the ability's cost
 * @param fizzleBefore released sooner than this many seconds, nothing happens and nothing is spent; zero for no
 *     such limit
 * @param cancelAfter held longer than this many seconds, the charge is lost; zero for no such limit. With
 *     {@code fizzleBefore} it makes a timing window
 */
public record Charge(List<Tier> tiers, double fizzleBefore, double cancelAfter) {

    /**
     * One tier of a charge.
     *
     * @param after seconds of charging at which the tier is reached; the first is usually zero
     * @param costTimes what the ability's cost is multiplied by when released at this tier
     */
    public record Tier(double after, double costTimes) {}

    public Charge {
        tiers = List.copyOf(Guard.notNull(tiers, "tiers"));
        if (tiers.isEmpty()) {
            throw new DomainException("A charge needs at least one tier");
        }
        for (int index = 1; index < tiers.size(); index++) {
            if (tiers.get(index).after() < tiers.get(index - 1).after()) {
                throw new DomainException("The tiers of a charge go from the weakest to the strongest");
            }
        }
    }

    /**
     * A charge whose tiers all cost the same.
     *
     * @param after the seconds at which each tier is reached, the weakest first
     */
    public static Charge reaching(double... after) {
        List<Tier> tiers = new ArrayList<>();
        for (double seconds : after) {
            tiers.add(new Tier(seconds, 1));
        }
        return new Charge(tiers, 0, 0);
    }

    /**
     * @param seconds how long it was charged
     * @return the strongest tier reached by then, from 0
     */
    public int tier(double seconds) {
        int reached = 0;
        for (int index = 0; index < tiers.size(); index++) {
            if (seconds >= tiers.get(index).after()) {
                reached = index;
            }
        }
        return reached;
    }
}
