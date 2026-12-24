package net.ofatech.helixcore.domain.model.power;

import java.util.Collection;
import java.util.OptionalDouble;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A passive number about a player, such as extra maximum health or a speed multiplier.
 *
 * @param id unique id, for example {@code helixcore:max-health}
 * @param stacking how bonuses from several sources combine
 * @param base the value with no bonuses: usually 0 for {@code ADD} and {@code MAX}, 1 for {@code MULTIPLY}
 */
public record Trait(String id, Stacking stacking, double base) {

    /** How bonuses from several sources combine. */
    public enum Stacking {
        /** Base plus every bonus. */
        ADD,
        /** Base times every bonus. */
        MULTIPLY,
        /** The largest of the base and the bonuses; for on/off traits use 1 for on. */
        MAX
    }

    public Trait {
        Guard.notBlank(id, "id");
        Guard.notNull(stacking, "stacking");
    }

    /**
     * @param bonus a bonus to this trait
     * @param fraction how much of it to give, from 0 to 1
     * @return that part of the bonus; empty for {@code MAX}, since half of an on/off trait means nothing
     */
    public OptionalDouble share(double bonus, double fraction) {
        return switch (stacking) {
            case ADD -> OptionalDouble.of(bonus * fraction);
            case MULTIPLY -> OptionalDouble.of(1 + (bonus - 1) * fraction);
            case MAX -> OptionalDouble.empty();
        };
    }

    public double combine(Collection<Double> bonuses) {
        double value = base;
        for (double bonus : bonuses) {
            value = switch (stacking) {
                case ADD -> value + bonus;
                case MULTIPLY -> value * bonus;
                case MAX -> Math.max(value, bonus);
            };
        }
        return value;
    }
}
