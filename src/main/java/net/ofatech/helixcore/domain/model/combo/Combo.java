package net.ofatech.helixcore.domain.model.combo;

import java.util.List;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A sequence of inputs that, pressed in order and in time, adds a result on top of what each input already did.
 *
 * @param id unique id, {@code modId:name}
 * @param steps the inputs in order; at least two
 * @param result what completing the combo triggers, usually a finisher ability's id
 */
public record Combo(String id, List<ComboStep> steps, String result) {

    public Combo {
        Guard.notBlank(id, "id");
        Guard.notBlank(result, "result");
        steps = List.copyOf(Guard.notNull(steps, "steps"));
        if (steps.size() < 2) {
            throw new DomainException("Combo " + id + " needs at least two steps");
        }
    }
}
