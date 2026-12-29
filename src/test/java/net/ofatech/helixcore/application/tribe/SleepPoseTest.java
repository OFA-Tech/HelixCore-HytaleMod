package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class SleepPoseTest {

    @Test
    void onlyAnAwakeBodyThatCannotWakeItselfIsStuck() {
        assertThat(SleepPose.stuck("Idle.Default", "Sleep", Set.of("Sleep"))).isTrue();
        assertThat(SleepPose.stuck("Alerted.Default", "Sleep", Set.of("Sleep"))).isTrue();
        assertThat(SleepPose.stuck("Sleep.Default", "Sleep", Set.of("Sleep"))).isFalse();
        assertThat(SleepPose.stuck("Sleep", "Sleep", Set.of("Sleep"))).isFalse();
        assertThat(SleepPose.stuck("Idle.Default", "Sleep", Set.of("Sleep", "Wake")))
                .isFalse();
        assertThat(SleepPose.stuck("Idle.Default", "Sit", Set.of())).isFalse();
        assertThat(SleepPose.stuck("Idle.Default", null, Set.of())).isFalse();
    }
}
