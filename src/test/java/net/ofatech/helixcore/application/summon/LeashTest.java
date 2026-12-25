package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LeashTest {

    @Test
    void anOwnerTakesTheSharedPartOfAHit() {
        assertThat(Leash.passed(10, 0.25)).isEqualTo(2.5f);
        assertThat(Leash.passed(10, 1)).isEqualTo(10f);
        assertThat(Leash.passed(10, 0)).isZero();
        assertThat(Leash.passed(0, 0.5)).isZero();
    }

    @Test
    void aLeashBringsOnlyThosePastItAndARecallBringsAll() {
        assertThat(Leash.brings(30, false, 30)).isFalse();
        assertThat(Leash.brings(30.5, false, 30)).isTrue();
        assertThat(Leash.brings(500, false, 0)).isFalse();
        assertThat(Leash.brings(0.5, true, 0)).isTrue();
        assertThat(Leash.brings(0, true, 30)).isFalse();
    }
}
