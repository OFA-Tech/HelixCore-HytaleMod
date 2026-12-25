package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AimsTest {

    @Test
    void aSummonIsAimedOnlyInItsTargetsWorldAndNeverAtItself() {
        assertThat(Assisting.aims("wolf", "boar", one -> true)).isTrue();
        assertThat(Assisting.aims("wolf", "boar", one -> false)).isFalse();
        assertThat(Assisting.aims("wolf", "wolf", one -> true)).isFalse();
    }
}
