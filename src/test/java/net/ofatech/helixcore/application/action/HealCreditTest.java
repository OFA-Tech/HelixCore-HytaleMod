package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class HealCreditTest {

    @Test
    void onlyAPlayerWhoRestoredSomebodyElsesHealthIsAHealer() {
        UUID ana = new UUID(0, 1);
        UUID bo = new UUID(0, 2);

        assertThat(ActionService.healedAnother(5, 8, ana, bo)).isTrue();
        assertThat(ActionService.healedAnother(8, 8, ana, bo)).isFalse();
        // A creature that heals has no player: nobody is credited, not even its owner.
        assertThat(ActionService.healedAnother(5, 8, null, bo)).isFalse();
        assertThat(ActionService.healedAnother(5, 8, ana, null)).isFalse();
        assertThat(ActionService.healedAnother(5, 8, ana, ana)).isFalse();
    }
}
