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
}
