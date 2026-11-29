package net.ofatech.helixcore.domain.model.power;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * An energy other than the game's Mana, such as blood or rage. A player has it only while one of their sources
 * gives it ({@link Contribution.EnergyAccess}).
 *
 * @param id the energy's id, as used in ability costs, for example {@code blood}
 * @param name the name players see
 * @param max the most a player can hold
 * @param perSecond how much comes back each second by itself; zero for energies refilled only by what the player
 *     does, negative for ones that drain
 * @param startsEmpty whether a player who never had it starts with none, as a currency does, instead of full
 */
public record Resource(String id, String name, double max, double perSecond, boolean startsEmpty) {

    /** An energy a new holder starts full of. */
    public Resource(String id, String name, double max, double perSecond) {
        this(id, name, max, perSecond, false);
    }

    /** The same energy, but a new holder starts with none: a currency, experience, rage. */
    public Resource startingEmpty() {
        return new Resource(id, name, max, perSecond, true);
    }

    /**
     * How much a player had at a moment; the amount now follows from the time passed, so nothing ticks.
     *
     * @param amount the amount at that moment
     * @param at the moment, in milliseconds since 1970
     */
    public record Pool(double amount, long at) {}

    /**
     * What is saved about one player's energies.
     *
     * @param pools the pool of each energy the player has used, by energy id
     */
    public record State(Map<String, Pool> pools) {

        public static final State EMPTY = new State(Map.of());

        public State {
            pools = pools == null ? Map.of() : Map.copyOf(pools);
        }

        public State with(String resourceId, Pool pool) {
            Map<String, Pool> next = new HashMap<>(pools);
            next.put(resourceId, pool);
            return new State(next);
        }
    }

    public Resource {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        if (max <= 0) {
            throw new DomainException("Energy " + id + " needs a maximum above zero");
        }
    }

    /**
     * @param state the player's energies
     * @param now the moment to ask about
     * @return how much the player has now, between zero and the maximum; a player who never used it starts full,
     *     or with none if the energy {@link #startsEmpty}
     */
    public double amount(State state, Instant now) {
        Pool pool = state.pools().get(id);
        if (pool == null) {
            return startsEmpty ? 0 : max;
        }
        double seconds =
                Duration.ofMillis(Math.max(0, now.toEpochMilli() - pool.at())).toMillis() / 1000.0;
        return clamp(pool.amount() + perSecond * seconds);
    }

    /**
     * @param state the player's energies
     * @param change how much to add; negative to take
     * @param now the moment of the change
     * @return the player's energies afterwards, kept between zero and the maximum
     */
    public State changed(State state, double change, Instant now) {
        return state.with(id, new Pool(clamp(amount(state, now) + change), now.toEpochMilli()));
    }

    private double clamp(double amount) {
        return Math.max(0, Math.min(max, amount));
    }
}
