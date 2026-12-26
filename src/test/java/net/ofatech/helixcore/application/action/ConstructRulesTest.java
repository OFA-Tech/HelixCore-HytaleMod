package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import net.ofatech.helixcore.domain.model.action.Blueprint;
import org.junit.jupiter.api.Test;

class ConstructRulesTest {

    @Test
    void aConstructFacesTheCompassDirectionMostLookedAt() {
        assertThat(Constructs.facing(0.9, 0.1)).containsExactly(1, 0);
        assertThat(Constructs.facing(-0.9, 0.1)).containsExactly(-1, 0);
        assertThat(Constructs.facing(0.1, 0.9)).containsExactly(0, 1);
        assertThat(Constructs.facing(0.1, -0.9)).containsExactly(0, -1);
    }

    @Test
    void aScanReadsABoxTwoBlocksAhead() {
        assertThat(Constructs.scanned(3))
                .hasSize(27)
                .startsWith(new Blueprint.Cell(2, 0, -1))
                .endsWith(new Blueprint.Cell(4, 2, 1));
    }

    @Test
    void aShapeOfAPlayersOwnStaysNoLongerThanTheLongest() {
        assertThat(Constructs.stays(Duration.ofSeconds(5))).isEqualTo(Duration.ofSeconds(5));
        assertThat(Constructs.stays(Duration.ofHours(1))).isEqualTo(Duration.ofMinutes(2));
    }
}
