package net.ofatech.helixcore.domain.model.power;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * Another shape a player can take for a while: a wolf, an alien, a suit powering up. While in it the player has
 * what it gives; a player is in one form at a time.
 *
 * @param id unique id, for example {@code mymod:wolf}
 * @param name the name players see
 * @param gives what the player has while in the form; a {@code Look} of feature {@code model} changes their body
 * @param lasts how long the form holds before it ends by itself; empty for until left
 * @param cooldown how long after it ends the form cannot be entered again
 */
public record Form(String id, String name, List<Contribution> gives, Optional<Duration> lasts, Duration cooldown) {

    public Form {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notNull(lasts, "lasts");
        Guard.notNull(cooldown, "cooldown");
        gives = List.copyOf(Guard.notNull(gives, "gives"));
        if (cooldown.isNegative()
                || lasts.filter(time -> time.isNegative() || time.isZero()).isPresent()) {
            throw new DomainException("Form " + id + " needs a time above zero and no negative cooldown");
        }
    }

    /** A form held until left, with no cooldown. */
    public static Form of(String id, String name, List<Contribution> gives) {
        return new Form(id, name, gives, Optional.empty(), Duration.ZERO);
    }

    public Form lasting(Duration time) {
        return new Form(id, name, gives, Optional.of(time), cooldown);
    }

    public Form withCooldown(Duration time) {
        return new Form(id, name, gives, lasts, time);
    }
}
