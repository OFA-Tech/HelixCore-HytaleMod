package net.ofatech.helixcore.domain.model.kind;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.DomainException;
import org.junit.jupiter.api.Test;

class ValuesTest {

    private final Values values = new Values(Map.of(
            "name",
            "Ana",
            "radius",
            6,
            "loud",
            true,
            "tags",
            List.of("a", "b"),
            "at",
            Map.of("x", 1),
            "steps",
            List.of(Map.of("x", 2))));

    @Test
    void eachFieldIsReadAsWhatItIs() {
        assertThat(values.text("name")).isEqualTo("Ana");
        assertThat(values.number("radius")).isEqualTo(6);
        assertThat(values.flag("loud")).isTrue();
        assertThat(values.texts("tags")).containsExactly("a", "b");
        assertThat(values.inside("at").number("x")).isEqualTo(1);
        assertThat(values.each("steps").get(0).number("x")).isEqualTo(2);
    }

    @Test
    void aMissingFieldHasADefaultOnlyWhereOneIsGiven() {
        assertThat(values.number("speed", 3)).isEqualTo(3);
        assertThat(values.text("title", "none")).isEqualTo("none");
        assertThat(values.flag("quiet")).isFalse();
        assertThat(values.texts("more")).isEmpty();
        assertThatThrownBy(() -> values.number("speed"))
                .isInstanceOf(DomainException.class)
                .hasMessage("speed is missing");
    }

    @Test
    void aWrongTypeNamesTheFieldEvenWithADefault() {
        assertThatThrownBy(() -> values.number("name", 1)).hasMessage("name must be a number");
        assertThatThrownBy(() -> values.each("tags")).hasMessage("tags must be a list of objects");
    }

    @Test
    void nothingChangesItAfterwards() {
        List<Object> list = new ArrayList<>(List.of("a"));
        Map<String, Object> fields = new HashMap<>(Map.of("tags", list));
        Values copy = new Values(fields);
        list.add("b");
        fields.put("other", 1);

        assertThat(copy).isEqualTo(new Values(Map.of("tags", List.of("a"))));
        assertThatThrownBy(() -> copy.fields().put("x", 1)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void aKindNeedsItsModInFront() {
        assertThat(Values.kindId("mymod:shockwave")).isEqualTo("mymod:shockwave");
        for (String wrong : new String[] {null, "shockwave", ":shockwave", "mymod:", " mymod:shockwave"}) {
            assertThatThrownBy(() -> Values.kindId(wrong)).isInstanceOf(DomainException.class);
        }
    }
}
