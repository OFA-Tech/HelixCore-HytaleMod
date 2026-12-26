package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.api.PlayerMovementApi;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.Test;

class SpeedFactorTest {

    private static final PlayerId PLAYER = PlayerId.of(UUID.randomUUID());

    // Factors by "mod name", as ControlCore keeps them.
    private final Map<String, Double> factors = new LinkedHashMap<>();
    private Error refuses;

    private final PlayerMovementApi movement = new PlayerMovementApi() {
        @Override
        public PlayerMovementApi actingFor(PlayerId player) {
            return this;
        }

        @Override
        public Result<Subscription> set(String modId, String name, PlayerId player, Stat stat, double factor) {
            assertThat(stat).isEqualTo(Stat.SPEED);
            if (refuses != null) {
                return Result.failure(refuses);
            }
            if (!(factor >= 0 && factor <= 5)) {
                return Result.failure(Error.validation("Movement.BadFactor", "0 to 5"));
            }
            factors.put(modId + " " + name, factor);
            return Result.success(() -> factors.remove(modId + " " + name));
        }

        @Override
        public boolean remove(String modId, String name, PlayerId player, Stat stat) {
            return factors.remove(modId + " " + name) != null;
        }

        @Override
        public int removeAll(String modId, PlayerId player) {
            throw new AssertionError("only its own factor");
        }

        @Override
        public void refresh(PlayerId player) {}

        @Override
        public List<Multiplier> list(PlayerId player) {
            return List.of();
        }

        @Override
        public Effective effective(PlayerId player, Stat stat) {
            throw new AssertionError("not asked");
        }
    };

    private static final String OURS = "OFATech:HelixCore helixcore:traits";

    private void speed(double value) {
        TraitValues.boost(movement, PLAYER, Map.of(TraitValues.MOVE_SPEED, value));
    }

    @Test
    void aPowerThatHoldsAPlayerStillGivesZeroAndNeverLess() {
        speed(0);
        assertThat(factors).containsExactly(Map.entry(OURS, 0.0));
        // From a boost, so a value ControlCore refuses would leave the boost in force.
        speed(2);
        speed(-0.3);
        assertThat(factors).containsExactly(Map.entry(OURS, 0.0));
    }

    @Test
    void allSpeedTraitsAreOneFactorOfFiveAtMost() {
        speed(2);
        speed(12);
        assertThat(factors).containsExactly(Map.entry(OURS, 5.0));
    }

    @Test
    void endingThePowerTakesOnlyOurOwnFactorAway() {
        factors.put("acme:moons acme:slow", 0.5);
        speed(2);

        TraitValues.boost(movement, PLAYER, Map.of());

        assertThat(factors).containsExactly(Map.entry("acme:moons acme:slow", 0.5));
    }

    @Test
    void aPlayerWhoJoinsAgainGetsTheFactorAgain() {
        speed(2);
        factors.clear();
        speed(2);
        assertThat(factors).containsExactly(Map.entry(OURS, 2.0));
    }

    @Test
    void aRefusedFactorIsSaid() {
        refuses = Error.conflict("Movement.TooMany", "full");
        assertThat(TraitValues.boost(movement, PLAYER, Map.of(TraitValues.MOVE_SPEED, 2.0)))
                .contains("Movement.TooMany");
        refuses = null;
        assertThat(TraitValues.boost(movement, PLAYER, Map.of(TraitValues.MOVE_SPEED, 2.0)))
                .isEmpty();
    }

    // ControlCore writes speed and jump; after a change of game mode or a reset it is its factor that brings them back.
    @Test
    void theGameIsNeverGivenASpeedAndControlCoreIsAskedAgainAfterAReset() {
        List<String> done = new ArrayList<>();
        TraitValues.Movement game = new TraitValues.Movement() {
            @Override
            public void allowFlight() {
                done.add("fly");
            }

            @Override
            public void putBack() {
                done.add("put back");
            }

            @Override
            public void refresh() {
                done.add("refresh");
            }
        };

        TraitValues.move(game, Map.of(TraitValues.MOVE_SPEED, 2.0), false);
        TraitValues.move(game, Map.of(TraitValues.FLIGHT, 1.0), false);
        TraitValues.move(game, Map.of(), true);

        assertThat(done).containsExactly("put back", "refresh", "fly", "refresh");
    }
}
