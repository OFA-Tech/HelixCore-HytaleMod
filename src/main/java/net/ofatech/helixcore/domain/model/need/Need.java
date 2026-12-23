package net.ofatech.helixcore.domain.model.need;

import java.util.List;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * Something a body must keep getting to live, such as food or water. Air is not a meter: see {@link Breath},
 * which uses the game's own breath. A need is a meter, which is an energy registered with no regeneration of its
 * own, so it shows as a bar like any other. Who has the need is who has the energy: a race gives it through a
 * gene, so a human can hunger while a vampire does not.
 *
 * <p>Every second the meter fills while the need is {@link #met} and drains while it is not. Food and water are
 * never met by standing somewhere: they are filled by whatever adds the energy (an item, an ability, a reaction
 * to a signal). A need with a condition, such as warmth in sunlight, fills wherever the condition holds.
 *
 * @param energy the id of the energy that is the meter
 * @param drainPerSecond how much is lost each second the need is not met
 * @param refillPerSecond how much comes back each second it is met
 * @param met whether the player is getting it right now, where they stand
 * @param warning what the player is told when the meter runs out; empty for nothing
 * @param whileEmpty what happens to the player every second the meter is empty, such as damage
 * @param penalties what the player carries for as long as the meter is empty, such as negative trait bonuses
 */
public record Need(
        String energy,
        double drainPerSecond,
        double refillPerSecond,
        Condition met,
        String warning,
        List<Action> whileEmpty,
        List<Contribution> penalties) {

    public Need {
        Guard.notBlank(energy, "energy");
        Guard.notNull(met, "met");
        Guard.notNull(warning, "warning");
        if (drainPerSecond < 0 || refillPerSecond < 0) {
            throw new DomainException("The need " + energy + " cannot drain or refill by less than zero");
        }
        whileEmpty = List.copyOf(whileEmpty);
        penalties = List.copyOf(penalties);
    }

    /**
     * A need filled only by consuming something, such as food or water.
     *
     * @param energy the id of the energy that is the meter
     * @param drainPerSecond how much is lost each second
     */
    public static Need consumed(String energy, double drainPerSecond) {
        return new Need(energy, drainPerSecond, 0, (player, facts) -> false, "", List.of(), List.of());
    }

    public Need withWarning(String text) {
        return new Need(energy, drainPerSecond, refillPerSecond, met, text, whileEmpty, penalties);
    }

    public Need withWhileEmpty(List<Action> actions) {
        return new Need(energy, drainPerSecond, refillPerSecond, met, warning, actions, penalties);
    }

    public Need withPenalties(List<Contribution> gives) {
        return new Need(energy, drainPerSecond, refillPerSecond, met, warning, whileEmpty, gives);
    }
}
