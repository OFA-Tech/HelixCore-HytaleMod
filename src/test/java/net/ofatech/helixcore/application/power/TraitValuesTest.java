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
            public void refresh() {
                done.add("refresh");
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
}
