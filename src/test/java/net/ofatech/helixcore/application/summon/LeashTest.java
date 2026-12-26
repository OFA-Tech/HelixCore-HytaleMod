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

    @Test
    void summonsAreLookedAtOnlyWhileSomeKindHasALeash() {
        assertThat(Leash.watches(java.util.List.of())).isFalse();
        assertThat(Leash.watches(java.util.List.of(new double[] {0, 0.5}))).isFalse();
        assertThat(Leash.watches(java.util.List.of(new double[] {0, 0.5}, new double[] {30, 0})))
                .isTrue();
    }

    @Test
    void onlyThoseInTheOwnersWorldArePastTheirOwnLeashAndBrought() {
        record One(String name, boolean here, double distance, double leash) {}
        var all = java.util.List.of(
                new One("near", true, 10, 30),
                new One("far", true, 40, 30),
                new One("elsewhere", false, 40, 30),
                new One("free", true, 40, 0));
        var brought = new java.util.ArrayList<String>();

        Leash.bring(all, One::here, One::distance, One::leash, false, one -> brought.add(one.name()));
        assertThat(brought).containsExactly("far");

        brought.clear();
        Leash.bring(all, One::here, One::distance, One::leash, true, one -> brought.add(one.name()));
        assertThat(brought).containsExactly("near", "far", "free");
    }

    @org.junit.jupiter.api.Test
    void onlyARealHitOnASharingSummonIsSplit() {
        org.assertj.core.api.Assertions.assertThat(Leash.shares(0.5, false, 10)).isTrue();
        org.assertj.core.api.Assertions.assertThat(Leash.shares(0, false, 10)).isFalse();
        org.assertj.core.api.Assertions.assertThat(Leash.shares(0.5, true, 10)).isFalse();
        org.assertj.core.api.Assertions.assertThat(Leash.shares(0.5, false, 0)).isFalse();
    }

    @org.junit.jupiter.api.Test
    void aKillIsCountedUnderTheRoleOrAsAPlayer() {
        org.assertj.core.api.Assertions.assertThat(Strikes.what("Wolf", false)).isEqualTo("Wolf");
        org.assertj.core.api.Assertions.assertThat(Strikes.what(null, true)).isEqualTo("player");
        org.assertj.core.api.Assertions.assertThat(Strikes.what(null, false)).isEmpty();
    }
}
