package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ActorRulesTest {

    @Test
    void anotherWorldIsNeverNear() {
        Object world = new Object();
        UUID close = UUID.randomUUID();
        UUID far = UUID.randomUUID();
        UUID elsewhere = UUID.randomUUID();
        UUID gone = UUID.randomUUID();
        Map<UUID, ActorRules.Spot> where = Map.of(
                close, new ActorRules.Spot(world, 2, 3, 6),
                far, new ActorRules.Spot(world, 2, 3, 6.1),
                elsewhere, new ActorRules.Spot(new Object(), 0, 0, 0));
        assertThat(ActorRules.near(
                        new ActorRules.Spot(world, 0, 0, 0), List.of(close, far, elsewhere, gone), where::get, 7))
                .containsExactly(close);
    }

    @Test
    void fightsAndHealth() {
        assertThat(ActorRules.fighting(1000, 6999)).isTrue();
        assertThat(ActorRules.fighting(1000, 7000)).isFalse();
        assertThat(ActorRules.healthFraction(25, 100)).isEqualTo(0.25);
        assertThat(ActorRules.healthFraction(0, 0)).isEqualTo(1);
        assertThat(ActorRules.hitPart(25, 100)).isEqualTo(0.25);
        assertThat(ActorRules.hitPart(250, 100)).isEqualTo(1);
        assertThat(ActorRules.hitPart(5, 0)).isZero();
    }
}
