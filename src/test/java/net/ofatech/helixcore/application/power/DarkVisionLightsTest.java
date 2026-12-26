package net.ofatech.helixcore.application.power;

import static net.ofatech.helixcore.application.power.DarkVisionLights.Change.NONE;
import static net.ofatech.helixcore.application.power.DarkVisionLights.Change.REMOVE;
import static net.ofatech.helixcore.application.power.DarkVisionLights.Change.SEND;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class DarkVisionLightsTest {

    private final DarkVisionLights lights = new DarkVisionLights();
    private final UUID player = UUID.randomUUID();

    @Test
    void theLightIsSentOnceAndAgainOnlyWhenThePlayerIsShownThemselvesAnew() {
        assertThat(lights.change(player, true, false)).isEqualTo(SEND);
        assertThat(lights.change(player, true, false)).isEqualTo(NONE);
        assertThat(lights.change(player, true, true)).isEqualTo(SEND);
    }

    @Test
    void onlyALightThatWasSentIsTakenAway() {
        assertThat(lights.change(player, false, true)).isEqualTo(NONE);
        lights.change(player, true, false);
        assertThat(lights.change(player, false, false)).isEqualTo(REMOVE);
        assertThat(lights.change(player, false, false)).isEqualTo(NONE);
    }

    @Test
    void afterALightOfTheirOwnTheOneLentIsSentAgain() {
        lights.change(player, true, false);
        lights.ownLight(player);
        assertThat(lights.change(player, true, false)).isEqualTo(SEND);
    }
}
