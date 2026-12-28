package net.ofatech.helixcore.domain.model.need;

import java.util.Map;

/**
 * What there is to breathe somewhere: each gas with its share of the air, from 0 to 1.
 *
 * @param gases the share of each gas, by a lower-case name such as {@code oxygen}
 */
public record Air(Map<String, Double> gases) {

    /** The air of an Earth-like world: ScienceCore's shares of the Earth's dry air, built in for when it is absent. */
    public static final Air EARTH =
            new Air(Map.of("nitrogen", 0.7808, "oxygen", 0.2095, "argon", 0.00934, "carbon-dioxide", 0.00042));

    /** Nothing to breathe: under water, or in a vacuum. */
    public static final Air NONE = new Air(Map.of());

    public Air {
        gases = Map.copyOf(gases);
    }

    /**
     * @param gas a gas, by name
     * @return its share of this air; zero if there is none
     */
    public double share(String gas) {
        return gases.getOrDefault(gas, 0.0);
    }
}
