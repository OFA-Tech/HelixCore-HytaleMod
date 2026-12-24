package net.ofatech.helixcore.domain.model.power;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition;

/**
 * Another shape a player can take for a while: a wolf, an alien, a suit powering up. While in it the player has
 * what it gives; a player is in one form at a time.
 *
 * @param id unique id, for example {@code mymod:wolf}
 * @param name the name players see
 * @param gives what the player has while in the form; a {@code Look} of feature {@code model} changes their body
 * @param lasts how long the form holds before it ends by itself; empty for until left
 * @param cooldown how long after it ends the form cannot be entered again
 * @param upkeep what holding it costs every second; when it cannot be paid the form ends. Empty for free
 * @param kept empty if the form ends when its player leaves the server; otherwise the player is in it again on
 *     joining, if this still holds then
 */
public record Form(
        String id,
        String name,
        List<Contribution> gives,
        Optional<Duration> lasts,
        Duration cooldown,
        Optional<Cost> upkeep,
        Optional<Condition> kept) {

    /** A form that ends when its player leaves the server. */
    public Form(
            String id,
            String name,
            List<Contribution> gives,
            Optional<Duration> lasts,
            Duration cooldown,
            Optional<Cost> upkeep) {
        this(id, name, gives, lasts, cooldown, upkeep, Optional.empty());
    }

    /** A form that costs nothing to hold. */
    public Form(String id, String name, List<Contribution> gives, Optional<Duration> lasts, Duration cooldown) {
        this(id, name, gives, lasts, cooldown, Optional.empty());
    }

    /**
     * @return this form costing that much every second it is held; it ends when it cannot be paid
     */
    public Form costing(Cost each) {
        return new Form(id, name, gives, lasts, cooldown, Optional.of(each), kept);
    }

    /**
     * @return this form, given again to a player who left the server while in it
     */
    public Form keptOnLogout() {
        return keptOnLogout((player, facts) -> true);
    }

    /**
     * @param condition asked when the player is back; if it does not hold, the player joins as themselves and the
     *     form's cooldown counts from when they left
     * @return this form, given again while the condition holds
     */
    public Form keptOnLogout(Condition condition) {
        return new Form(id, name, gives, lasts, cooldown, upkeep, Optional.of(condition));
    }

    public Form {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notNull(lasts, "lasts");
        Guard.notNull(cooldown, "cooldown");
        Guard.notNull(upkeep, "upkeep");
        Guard.notNull(kept, "kept");
        gives = List.copyOf(Guard.notNull(gives, "gives"));
        if (cooldown.isNegative()
                || lasts.filter(time -> time.isNegative() || time.isZero()).isPresent()) {
            throw new DomainException("Form " + id + " needs a time above zero and no negative cooldown");
        }
    }

    /** A form held until left, with no cooldown. */
    public static Form of(String id, String name, List<Contribution> gives) {
        return new Form(id, name, gives, Optional.empty(), Duration.ZERO, Optional.empty());
    }

    public Form lasting(Duration time) {
        return new Form(id, name, gives, Optional.of(time), cooldown, upkeep, kept);
    }

    public Form withCooldown(Duration time) {
        return new Form(id, name, gives, lasts, time, upkeep, kept);
    }
}
