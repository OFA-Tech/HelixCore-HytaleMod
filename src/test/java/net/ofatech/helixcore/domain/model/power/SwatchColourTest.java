package net.ofatech.helixcore.domain.model.power;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SwatchColourTest {

    private final Map<String, String[]> eyes = new LinkedHashMap<>();
    private final Map<String, Map<String, String[]>> sets = new LinkedHashMap<>();

    private Optional<String> of(String feature, String value) {
        return SwatchColour.of(feature, () -> eyes.get(value), sets, set -> set.get(value));
    }

    private void set(String name, String value, String... colours) {
        sets.computeIfAbsent(name, any -> new LinkedHashMap<>()).put(value, colours);
    }

    @Test
    void anEyeColourComesFromTheEyesFirst() {
        set("Skin", "Green", "#skin");
        eyes.put("Green", new String[] {"#eye", "#second"});

        assertThat(of("eyes", "Green")).contains("#eye");
        assertThat(of("bodyCharacteristic", "Green")).contains("#skin");
    }

    @Test
    void anEyeColourTheEyesLackFallsToTheSets() {
        set("Skin", "Red", "#skin");

        assertThat(of("eyes", "Red")).contains("#skin");
    }

    @Test
    void hairAndSkinShareNamesSoThePartsOwnSetIsAskedFirst() {
        set("Other", "Black", "#other");
        set("Skin", "Black", "#skin");
        set("Hair", "Black", "#hair");

        for (String hairy : new String[] {"haircut", "eyebrows", "facialHair"}) {
            assertThat(of(hairy, "Black")).contains("#hair");
        }
        assertThat(of("bodyCharacteristic", "Black")).contains("#skin");
    }

    @Test
    void aColourThePartsSetLacksComesFromAnySet() {
        set("Hair", "Black", "#hair");
        set("Fur", "Snow", "#fur");

        assertThat(of("haircut", "Snow")).contains("#fur");
        assertThat(of("bodyCharacteristic", "Black")).contains("#hair");
    }

    @Test
    void anUnknownOrColourlessNameDrawsNothing() {
        set("Skin", "Blank");
        set("Hair", "Blank", "#hair");

        assertThat(of("bodyCharacteristic", "Nowhere")).isEmpty();
        assertThatCode(() -> assertThat(of("bodyCharacteristic", "Blank")).isEmpty())
                .doesNotThrowAnyException();
    }
}
