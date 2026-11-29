package net.ofatech.helixcore.domain.model.power;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SkinPartTest {

    @Test
    void aColourKeepsThePlayersPartAndItsVariant() {
        assertThat(SkinPart.apply("Eyes_Almond.Blue", "Red")).isEqualTo("Eyes_Almond.Red");
        assertThat(SkinPart.apply("Hair_Long.Brown.Braided", "White")).isEqualTo("Hair_Long.White.Braided");
        assertThat(SkinPart.apply("Body_Default", "Pale")).isEqualTo("Body_Default.Pale");
    }

    @Test
    void aWholePartReplacesWhatThePlayerHad() {
        assertThat(SkinPart.apply("Ears_Round.Tan", "Ears_Pointed.Tan")).isEqualTo("Ears_Pointed.Tan");
        assertThat(SkinPart.apply(null, "Horns_Ram.Black")).isEqualTo("Horns_Ram.Black");
    }

    @Test
    void aColourForAPartThePlayerDoesNotHaveChangesNothing() {
        assertThat(SkinPart.apply(null, "Red")).isNull();
        assertThat(SkinPart.apply("Eyes_Almond.Blue", " ")).isEqualTo("Eyes_Almond.Blue");
    }
}
