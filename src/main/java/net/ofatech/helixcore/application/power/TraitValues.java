package net.ofatech.helixcore.application.power;

import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.PlayerMovementApi;
import net.ofatech.controlcore.domain.model.PlayerId;

/** What the values of the stat and movement traits mean for a holder, apart from the game. */
public final class TraitValues {

    public static final String FLIGHT = "helixcore:flight";
    public static final String MOVE_SPEED = "helixcore:move-speed";

    /** The movement settings HelixCore still touches. Speed and jump are ControlCore's to write. */
    public interface Movement {
        void allowFlight();

        /** Puts every setting back to the game's own, speed and jump included. */
        void putBack();

        /** Has ControlCore write speed and jump again. */
        void refresh();
    }

    private static final String MOD = "OFATech:HelixCore";
    private static final String FACTOR = "helixcore:traits";
    private static final double MOST_SPEED = 5;

    private TraitValues() {}

    public static void move(Movement movement, Map<String, Double> values, boolean frozen) {
        if (frozen) {
            return;
        }
        if (flies(values)) {
            movement.allowFlight();
        } else {
            movement.putBack();
        }
        movement.refresh();
    }

    /**
     * Hands the speed traits to ControlCore as one factor; a freeze there wins over it.
     *
     * @return the code of a refusal
     */
    public static Optional<String> boost(PlayerMovementApi movement, PlayerId player, Map<String, Double> values) {
        double factor = Math.min(MOST_SPEED, Math.max(0, values.getOrDefault(MOVE_SPEED, 1.0)));
        if (factor == 1) {
            movement.remove(MOD, FACTOR, player, PlayerMovementApi.Stat.SPEED);
            return Optional.empty();
        }
        var set = movement.set(MOD, FACTOR, player, PlayerMovementApi.Stat.SPEED, factor);
        return set.isSuccess() ? Optional.empty() : Optional.of(set.error().code());
    }

    public static boolean flies(Map<String, Double> values) {
        return values.getOrDefault(FLIGHT, 0.0) > 0;
    }

    /** A bonus of nothing takes the modifier off; any other is added to the maximum. */
    public static boolean modifies(double bonus) {
        return bonus != 0;
    }
}
