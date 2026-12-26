package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class TraitValuesTest {

    @Test
    void onlyAFlightValueAboveZeroLetsAHolderFly() {
        assertThat(TraitValues.flies(Map.of())).isFalse();
        assertThat(TraitValues.flies(Map.of(TraitValues.FLIGHT, 0.0))).isFalse();
        assertThat(TraitValues.flies(Map.of(TraitValues.FLIGHT, 1.0))).isTrue();
    }

    @Test
    void theSpeedTraitIsAFactorOnTheBaseSpeed() {
        assertThat(TraitValues.speed(5, Map.of())).isEqualTo(5);
        assertThat(TraitValues.speed(5, Map.of(TraitValues.MOVE_SPEED, 2.0))).isEqualTo(10);
    }

    @Test
    void aFrozenPlayersMovementIsNotTouched() {
        java.util.List<String> done = new java.util.ArrayList<>();
        TraitValues.Movement movement = new TraitValues.Movement() {
            @Override
            public void allowFlight() {
                done.add("fly");
            }

            @Override
            public void putBack() {
                done.add("put back");
            }

            @Override
            public float defaultSpeed() {
                return 5;
            }

            @Override
            public void speed(float speed) {
                done.add("speed");
            }
        };

        TraitValues.move(movement, Map.of(TraitValues.MOVE_SPEED, 2.0), true);
        TraitValues.move(movement, Map.of(TraitValues.FLIGHT, 1.0), true);

        assertThat(done).isEmpty();
    }

    @org.junit.jupiter.api.Test
    void onlyABonusOfNothingTakesTheModifierOff() {
        org.assertj.core.api.Assertions.assertThat(TraitValues.modifies(0)).isFalse();
        org.assertj.core.api.Assertions.assertThat(TraitValues.modifies(5)).isTrue();
        org.assertj.core.api.Assertions.assertThat(TraitValues.modifies(-5)).isTrue();
    }

    private static java.util.List<String> moved(Map<String, Double> values) {
        java.util.List<String> done = new java.util.ArrayList<>();
        TraitValues.move(
                new TraitValues.Movement() {
                    private float base = 8;

                    @Override
                    public void allowFlight() {
                        done.add("fly");
                    }

                    @Override
                    public void putBack() {
                        base = 5;
                        done.add("put back");
                    }

                    @Override
                    public float defaultSpeed() {
                        return base;
                    }

                    @Override
                    public void speed(float speed) {
                        done.add("speed " + speed);
                    }
                },
                values,
                false);
        return done;
    }

    @Test
    void theSpeedIsSetAfterTheSettingsArePutBackSoItIsNotLost() {
        assertThat(moved(Map.of(TraitValues.MOVE_SPEED, 2.0))).containsExactly("put back", "speed 10.0");
        assertThat(moved(Map.of(TraitValues.FLIGHT, 1.0, TraitValues.MOVE_SPEED, 2.0)))
                .containsExactly("fly", "speed 16.0");
    }

    @org.junit.jupiter.api.Test
    void speedIsNeverBelowZero() {
        assertThat(TraitValues.speed(5, java.util.Map.of(TraitValues.MOVE_SPEED, -0.3)))
                .isZero();
        assertThat(TraitValues.speed(5, java.util.Map.of(TraitValues.MOVE_SPEED, 0.0)))
                .isZero();
    }
}
