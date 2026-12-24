package net.ofatech.helixcore.domain.model.power;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.helixcore.domain.model.power.Trait.Stacking;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

class TraitTest {

    @Test
    void aShareOfABonusFollowsHowTheTraitStacks() {
        assertThat(new Trait("demo:health", Stacking.ADD, 0).share(10, 0.5)).hasValue(5);
        assertThat(new Trait("demo:speed", Stacking.MULTIPLY, 1).share(1.2, 0.5).orElseThrow())
                .isEqualTo(1.1, Offset.offset(1e-9));
        assertThat(new Trait("demo:gills", Stacking.MAX, 0).share(1, 0.5)).isEmpty();
    }
}
