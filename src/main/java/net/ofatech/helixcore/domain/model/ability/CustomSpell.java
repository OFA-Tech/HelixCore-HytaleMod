package net.ofatech.helixcore.domain.model.ability;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.action.Action;

/**
 * A spell a player put together themselves from parts they have learnt: an element, a shape and a strength.
 * Fire as a bolt, frost as a burst, stone around the caster. It costs what its parts cost.
 *
 * @param elementId the element
 * @param shapeId the shape
 * @param strength how strong, from 1 up
 */
public record CustomSpell(String elementId, String shapeId, int strength) {

    /** The id of the ability that casts a player's own spell. */
    public static final String ABILITY = "helixcore:custom-spell";

    /** The trait that says how strong a spell a player can compose; with none, strength 1. */
    public static final String STRENGTH = "helixcore:spell-strength";

    /**
     * What a spell is made of. A player can use it while they have the trait named by its id above zero, so a
     * gene, a tree node or a scroll teaches it.
     *
     * @param id unique id, and the trait that teaches it, such as {@code mymod:fire}
     * @param name what players see
     * @param energyId the energy a spell of it costs
     * @param cost what one strength of it costs
     * @param damage what one strength of it does to each target
     * @param markId a mark it leaves on each target, to react with others; empty for none
     * @param status a timed trait bonus it puts on each target; empty for none
     */
    public record Element(
            String id,
            String name,
            String energyId,
            double cost,
            double damage,
            String markId,
            Optional<Action.Bonus> status) {

        public Element {
            Guard.notBlank(id, "id");
            Guard.notBlank(name, "name");
            Guard.notBlank(energyId, "energyId");
            Guard.notNull(markId, "markId");
            Guard.notNull(status, "status");
            if (cost < 0 || damage < 0) {
                throw new DomainException("The element " + id + " cannot cost or do less than nothing");
            }
        }
    }

    /**
     * Where a spell goes. Learnt as an element is, by the trait named by its id.
     *
     * @param id unique id, and the trait that teaches it, such as {@code mymod:bolt}
     * @param name what players see
     * @param target who it reaches
     * @param range how far, in blocks
     * @param costTimes what the element's cost is multiplied by: a burst costs more than a bolt
     * @param cooldown how long before the spell can be cast again
     */
    public record Shape(
            String id, String name, Action.Target target, double range, double costTimes, Duration cooldown) {

        public Shape {
            Guard.notBlank(id, "id");
            Guard.notBlank(name, "name");
            Guard.notNull(target, "target");
            Guard.notNull(cooldown, "cooldown");
            if (range < 0 || costTimes <= 0) {
                throw new DomainException("The shape " + id + " needs a range of zero or more and a cost above zero");
            }
        }
    }

    /**
     * What is saved about one player's spell.
     *
     * @param spell the spell they composed, if any
     */
    public record State(CustomSpell spell) {

        public static final State EMPTY = new State(null);
    }

    public CustomSpell {
        Guard.notBlank(elementId, "elementId");
        Guard.notBlank(shapeId, "shapeId");
        if (strength < 1) {
            throw new DomainException("A spell is of strength 1 or more");
        }
    }

    /**
     * @return what casting costs
     */
    public Cost cost(Element element, Shape shape) {
        return new Cost(element.energyId(), element.cost() * shape.costTimes() * strength);
    }

    /**
     * @return what casting does
     */
    public List<Action> actions(Element element, Shape shape) {
        List<Action> actions = new ArrayList<>();
        if (element.damage() > 0) {
            actions.add(new Action.Damage(shape.target(), shape.range(), element.damage() * strength));
        }
        if (!element.markId().isEmpty()) {
            actions.add(new Action.Mark(
                    shape.target(), shape.range(), element.markId(), strength, 5, Duration.ofSeconds(10)));
        }
        element.status()
                .ifPresent(status -> actions.add(new Action.Status(
                        shape.target(), shape.range(), status.traitId(), status.value(), status.time())));
        return actions;
    }
}
