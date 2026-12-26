package net.ofatech.helixcore.domain.model.need;

import java.util.List;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * Something that harms a body for as long as it is exposed to it: sunlight on a vampire, holy ground, the full
 * moon. Unlike a need it has no meter: the harm starts when the condition holds and stops when it no longer does.
 *
 * <p>A player has the weakness while the trait named by {@link #id} is above zero, so a race gives it through a
 * gene with a trait bonus of 1 on that id, and anything that sets the trait to zero or below takes it away: a
 * ring that protects from the sun gives the same trait a bonus of -1.
 *
 * <p>For a weakness to what hits a body, not to where it stands, use the traits
 * {@code helixcore:resistance-<cause>}, {@code helixcore:weakness-to-<species tag>} and
 * {@code helixcore:weakness-item-<item id>} instead.
 *
 * @param id the weakness's id, which is also the id of the trait that gives it, such as {@code mymod:sunburn}
 * @param nameText the name players see, as translatable text; {@link #name()} is its English fallback
 * @param when what the player must be exposed to
 * @param warningText what the player is told when the exposure begins; empty for nothing
 * @param whileExposed what happens to the player every second of exposure, such as damage
 * @param carries what the player carries for as long as they are exposed, such as negative trait bonuses
 */
public record Weakness(
        String id,
        Text nameText,
        Condition when,
        Text warningText,
        List<Action> whileExposed,
        List<Contribution> carries) {

    public Weakness {
        Guard.notBlank(id, "id");
        Guard.notBlank(Guard.notNull(nameText, "name").fallbackText(), "name");
        Guard.notNull(when, "when");
        Guard.notNull(warningText, "warning");
        whileExposed = List.copyOf(Guard.notNull(whileExposed, "whileExposed"));
        carries = List.copyOf(Guard.notNull(carries, "carries"));
    }

    /** Old form for addons and docs: fixed English text, shown to every player unchanged. */
    public Weakness(
            String id,
            String name,
            Condition when,
            String warning,
            List<Action> whileExposed,
            List<Contribution> carries) {
        this(
                id,
                Text.of(Guard.notNull(name, "name")),
                when,
                Text.of(Guard.notNull(warning, "warning")),
                whileExposed,
                carries);
    }

    /** The name players see: the English fallback, translated at the place that shows it. */
    public String name() {
        return nameText.fallbackText();
    }

    /** The warning players see: the English fallback, translated at the place that shows it. */
    public String warning() {
        return warningText.fallbackText();
    }
}
