package net.ofatech.helixcore.application.world;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FactRulesTest {

    @Test
    void sunlightNeedsDayAndEnoughLightFromTheSky() {
        assertThat(FactRules.night(0.19)).isTrue();
        assertThat(FactRules.night(0.2)).isFalse();
        assertThat(FactRules.inSunlight(1, 10)).isTrue();
        assertThat(FactRules.inSunlight(1, 9)).isFalse();
        assertThat(FactRules.inSunlight(0.5, 15)).isFalse();
        assertThat(FactRules.inSunlight(0.19, 100)).isFalse();
    }

    @Test
    void daysCountFromTheStartAlsoBeforeIt() {
        assertThat(FactRules.day(250, 50, 100)).isEqualTo(2);
        assertThat(FactRules.day(49, 50, 100)).isEqualTo(-1);
    }

    @Test
    void reputationMovesInWholeNumbers() {
        assertThat(FactRules.reputation(2.5)).isEqualTo(3);
        assertThat(FactRules.reputation(0.4)).isZero();
        assertThat(FactRules.reputation(-1.6)).isEqualTo(-2);
    }
}
