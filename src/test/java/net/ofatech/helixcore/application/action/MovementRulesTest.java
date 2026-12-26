package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.UUID;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;

class MovementRulesTest {

    @Test
    void aFrozenPlayerIsNotMovedButACreatureAndAFreePlayerAre() {
        UUID ana = UUID.randomUUID();
        assertThat(MovementRules.movable(ana, ana::equals)).isFalse();
        assertThat(MovementRules.movable(UUID.randomUUID(), ana::equals)).isTrue();
        assertThat(MovementRules.movable(null, player -> true)).isTrue();
    }

    @Test
    void aGrabNeedsSomebodyElseWhoIsNotSpared() {
        UUID ana = UUID.randomUUID();
        UUID bo = UUID.randomUUID();
        BiPredicate<UUID, UUID> spared = (holder, target) -> holder.equals(ana) && target.equals(bo);

        assertThat(MovementRules.grabs(true, false, ana, null, spared)).isTrue();
        assertThat(MovementRules.grabs(true, false, bo, ana, spared)).isTrue();
        assertThat(MovementRules.grabs(true, false, ana, bo, spared)).isFalse();
        assertThat(MovementRules.grabs(true, true, ana, null, spared)).isFalse();
        assertThat(MovementRules.grabs(false, false, ana, null, spared)).isFalse();
    }

    @Test
    void landingAndBreakingNeedSpeed() {
        assertThat(MovementRules.hardLanding(14, 1)).isTrue();
        assertThat(MovementRules.hardLanding(13.9, 1)).isFalse();
        assertThat(MovementRules.hardLanding(20, 0)).isFalse();
        assertThat(MovementRules.breaks(true, 8)).isTrue();
        assertThat(MovementRules.breaks(true, 7.9)).isFalse();
        assertThat(MovementRules.breaks(false, 20)).isFalse();
        assertThat(MovementRules.around(5, 6, 7).stream().map(Arrays::toString).distinct())
                .hasSize(27)
                .contains("[4, 5, 6]", "[5, 6, 7]", "[6, 7, 8]");
    }

    @Test
    void aRopePullsOnlyWhenStretched() {
        assertThat(MovementRules.ropePull(5, 5, 3)).isEmpty();
        assertThat(MovementRules.ropePull(0, -1, 3)).isEmpty();
        assertThat(MovementRules.ropePull(7, 5, 3)).hasValue(15);
        assertThat(MovementRules.ropePull(7, 5, -3)).hasValue(12);
    }

    @Test
    void aHoldFollowsAtACappedSpeedAndBreaksWhenTooFar() {
        assertThat(MovementRules.holdFactor(2)).isEqualTo(8);
        assertThat(MovementRules.holdFactor(10)).isEqualTo(3);
        assertThat(MovementRules.holdBroken(40)).isFalse();
        assertThat(MovementRules.holdBroken(40.1)).isTrue();
    }

    @Test
    void aFlickThrowsHarderUpToACapAndAHardThrowHurtsWhereItStops() {
        assertThat(MovementRules.flickFactor(10, 20)).isZero();
        assertThat(MovementRules.flickFactor(20, 20)).isEqualTo(1.15);
        assertThat(MovementRules.flickFactor(90, 20)).isEqualTo(0.5);
        assertThat(MovementRules.hurtsOnImpact(12)).isTrue();
        assertThat(MovementRules.hurtsOnImpact(11.9)).isFalse();
        assertThat(MovementRules.throwOver(3000)).isFalse();
        assertThat(MovementRules.throwOver(3001)).isTrue();
        assertThat(MovementRules.stopped(250, 0.35, 1, 1)).isTrue();
        assertThat(MovementRules.stopped(250, 0.36, 1, 1)).isFalse();
        assertThat(MovementRules.stopped(249, 0, 1, 1)).isFalse();
        assertThat(MovementRules.stopped(250, 0, 0, 1)).isFalse();
        assertThat(MovementRules.impactDamage(20)).isEqualTo(13);
    }
}
