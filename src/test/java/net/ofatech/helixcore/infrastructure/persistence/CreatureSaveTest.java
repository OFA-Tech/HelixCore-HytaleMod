package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CreatureSaveTest {

    private final List<Integer> given = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();

    private String update(String text, int next) {
        return CreatureSave.update(
                text,
                saved -> {
                    given.add(saved);
                    return next;
                },
                (message, cause) -> errors.add(message));
    }

    @Test
    void theLevelComesBack() {
        String saved = update("", 12);
        assertThat(update(saved, 12)).isEqualTo(saved);

        assertThat(given).containsExactly(0, 12);
        assertThat(saved).contains("\"version\":1");
        assertThat(errors).isEmpty();
    }

    @Test
    void noVersionMeansZero() {
        assertThat(update("{\"level\":9}", 9)).contains("\"version\":1").contains("\"level\":9");
        assertThat(given).containsExactly(9);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"version\":2,\"level\":9}",
                "{\"version\":1,\"level\":\"high\"}",
                "{\"version\":1,\"level\":-3}",
                "{\"version\":1,",
                "[]"
            })
    void whatCannotBeReadIsKeptAndDoesNothing(String text) {
        assertThat(update(text, 12)).isEqualTo(text);

        assertThat(given)
                .as("the creature still gets a level, only not from there")
                .containsExactly(0);
        assertThat(errors).hasSize(1);
    }
}
