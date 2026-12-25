package net.ofatech.helixcore.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class LaterTest {

    @Test
    void oneThatThrowsDoesNotSkipTheRest() {
        List<String> ran = new ArrayList<>();

        assertThatThrownBy(() -> {
                    try (var _ = Later.hold()) {
                        Later.run(() -> {
                            throw new IllegalStateException("first");
                        });
                        Later.run(() -> ran.add("second"));
                    }
                })
                .hasMessage("first");

        assertThat(ran).containsExactly("second");
    }

    @Test
    void anErrorInOneStepCostsTheOthersNothing() {
        List<String> ran = new ArrayList<>();

        assertThatThrownBy(() -> {
                    try (var _ = Later.hold()) {
                        Later.guarded(() -> {
                            throw new AssertionError("broken");
                        });
                        Later.guarded(() -> ran.add("next"));
                    }
                })
                .hasMessage("broken");

        assertThat(ran).containsExactly("next");
    }
}
