package net.ofatech.helixcore.domain.model.need;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition;

/**
 * A calendar that repeats: a number of days, with names for ranges of them. A moon of 16 days with a full moon on
 * day 8, a week with a market day, a year with seasons. Its phases are conditions, so a gene can wake, a need
 * fill or a form be allowed only during one.
 *
 * <p>It counts the days of the world the player is in, so every player of a world is in the same phase. For the
 * game's own moon, use {@link Condition#moonPhase(int...)} instead.
 *
 * @param id unique id, for example {@code mymod:moon}
 * @param name the name players see
 * @param days how many days one round takes; 1 or more
 * @param phases the named ranges; days no phase covers have no name
 */
public record Cycle(String id, String name, int days, List<Phase> phases) {

    /**
     * A named range of days of the cycle.
     *
     * @param name the name players see, and the name conditions ask for
     * @param from its first day, from 0
     * @param to its last day
     */
    public record Phase(String name, int from, int to) {

        public Phase {
            Guard.notBlank(name, "name");
            if (from < 0 || to < from) {
                throw new DomainException("The phase " + name + " needs days from 0 up, the first before the last");
            }
        }
    }

    public Cycle {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        phases = List.copyOf(Guard.notNull(phases, "phases"));
        if (days < 1) {
            throw new DomainException("The cycle " + id + " needs at least one day");
        }
    }

    /**
     * @param day a day of the world, counted from its beginning
     * @return the phase that day is in
     */
    public Optional<Phase> phase(long day) {
        int at = (int) Math.floorMod(day, (long) days);
        return phases.stream()
                .filter(phase -> at >= phase.from() && at <= phase.to())
                .findFirst();
    }

    /**
     * @param phaseName the name of one of the phases
     * @return a condition that holds while the player's world is in that phase
     */
    public Condition during(String phaseName) {
        return (player, facts) -> phase(facts.day(player))
                .map(Phase::name)
                .filter(phaseName::equals)
                .isPresent();
    }
}
