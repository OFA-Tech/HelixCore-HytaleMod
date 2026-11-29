package net.ofatech.helixcore.domain.model.genetics;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import org.junit.jupiter.api.Test;

class GeneTriggerTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());

    private static PlayerFacts inZone(int zone) {
        return new PlayerFacts() {
            @Override
            public boolean inSunlight(PlayerId player) {
                return false;
            }

            @Override
            public double healthFraction(PlayerId player) {
                return 1;
            }

            @Override
            public boolean night(PlayerId player) {
                return false;
            }

            @Override
            public int zone(PlayerId player) {
                return zone;
            }
        };
    }

    @Test
    void aZoneConditionHoldsInAnyOfItsZonesAndNeverWhereThereIsNoZone() {
        Condition condition = Condition.inZone(7, 19);

        assertThat(condition.holds(ANA, inZone(19))).isTrue();
        assertThat(condition.holds(ANA, inZone(3))).isFalse();
        assertThat(Condition.inZone(-1).holds(ANA, inZone(-1))).isFalse();
    }
}
