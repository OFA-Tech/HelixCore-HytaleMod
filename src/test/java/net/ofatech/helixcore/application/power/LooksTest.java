package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class LooksTest {

    @Test
    void aBodyIsLeftAloneOnlyIfItNeverHadALook() {
        assertThat(Looks.nothing(Map.of(), false)).isTrue();
        assertThat(Looks.nothing(Map.of(), true)).isFalse();
        assertThat(Looks.nothing(Map.of("scale", "2"), false)).isFalse();
    }

    @Test
    void sizeAndModelAreNotSkinParts() {
        Map<String, String> looks = Map.of("scale", "1.5", "model", "Wolf", "ears", "Pointed");
        assertThat(Looks.scale(looks)).isEqualTo(1.5f);
        assertThat(Looks.scale(Map.of())).isEqualTo(1);
        assertThat(Looks.parts(looks)).containsExactly(Map.entry("ears", "Pointed"));
    }
}
