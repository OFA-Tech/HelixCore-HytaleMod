package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class WallClimbRulesTest {

    @Test
    void walkingIntoAWallGoesUpCrouchingGoesDownAndNeitherSticks() {
        assertThat(WallClimbRules.climb(true, true, false, false))
                .isEqualTo(new WallClimbRules.Climb(false, true, false));
        assertThat(WallClimbRules.climb(true, true, false, true))
                .isEqualTo(new WallClimbRules.Climb(false, false, true));
        assertThat(WallClimbRules.climb(true, false, true, false))
                .isEqualTo(new WallClimbRules.Climb(true, false, false));
        // Standing beside a wall, or in the air with none, is not climbing.
        assertThat(WallClimbRules.climb(true, false, false, true))
                .isEqualTo(new WallClimbRules.Climb(false, false, false));
        assertThat(WallClimbRules.climb(false, true, true, false))
                .isEqualTo(new WallClimbRules.Climb(false, false, false));
        assertThat(WallClimbRules.vertical(false, false)).isEqualTo(7f);
        assertThat(WallClimbRules.vertical(true, false)).isEqualTo(9f);
        assertThat(WallClimbRules.vertical(false, true)).isEqualTo(-4f);
    }

    @Test
    void theWallLookedAtIsFoundAndTheFloorIsNotAWall() {
        // Yaw 0 looks towards -z.
        assertThat(WallClimbRules.wall(0.5, 10, 0.5, 0, (x, y, z) -> z == -1))
                .hasValueSatisfying(way -> assertThat(way.z()).isEqualTo(-1));
        assertThat(WallClimbRules.wall(0.5, 10, 0.5, 0, (x, y, z) -> z == 1)).isEmpty();
        assertThat(WallClimbRules.wall(0.5, 10, 0.5, 0, (x, y, z) -> y == 10)).isEmpty();
    }

    @Test
    void flightIsPutBackToWhatThePlayerMayDo() {
        assertThat(WallClimbRules.released(true, "normal", "forced", "allowed", "disabled"))
                .isEqualTo("allowed");
        assertThat(WallClimbRules.released(false, "normal", "forced", "allowed", "disabled"))
                .isEqualTo("normal");
        assertThat(WallClimbRules.released(false, "forced", "forced", "allowed", "disabled"))
                .isEqualTo("disabled");
    }
}
