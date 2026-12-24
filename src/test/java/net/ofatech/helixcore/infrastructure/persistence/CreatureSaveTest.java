package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Row;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CreatureSaveTest {

    private static final CreatureMemory GRUDGE = new CreatureMemory(Map.of(
            new UUID(0, 1), new Row(0.1, -0.5, Instant.parse("2026-12-24T12:00:00Z")),
            new UUID(0, 2), new Row(0.7, 0.25, Instant.parse("2026-12-20T08:30:00Z"))));

    private final List<String> errors = new ArrayList<>();

    private CreatureSave read(String text) {
        return CreatureSave.read(text, (message, cause) -> errors.add(message));
    }

    @Test
    void theLevelAndTheMemoryComeBack() {
        CreatureSave saved = read("").with(12, GRUDGE);
        CreatureSave back = read(saved.text());

        assertThat(saved.text()).contains("\"version\":1");
        assertThat(back.level()).isEqualTo(12);
        assertThat(back.memory()).isEqualTo(GRUDGE);
        assertThat(back.with(12, GRUDGE).text()).as("nothing changed").isEqualTo(saved.text());
        assertThat(errors).isEmpty();
    }

    @Test
    void aCreatureWithoutAVersionOrAMemoryLoads() {
        CreatureSave saved = read("{\"level\":9}");

        assertThat(saved.level()).isEqualTo(9);
        assertThat(saved.memory()).isEqualTo(CreatureMemory.EMPTY);
        assertThat(saved.with(9, CreatureMemory.EMPTY).text()).contains("\"version\":1");
        assertThat(errors).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"version\":2,\"level\":9}",
                "{\"version\":1,\"level\":\"high\"}",
                "{\"version\":1,\"level\":-3}",
                "{\"version\":1,\"level\":9,\"memory\":{\"nobody\":{}}}",
                "{\"version\":1,",
                "[]"
            })
    void whatCannotBeReadIsKeptAndDoesNothing(String text) {
        CreatureSave saved = read(text);

        assertThat(saved.level()).isZero();
        assertThat(saved.memory()).isEqualTo(CreatureMemory.EMPTY);
        assertThat(saved.with(12, GRUDGE).text()).isEqualTo(text);
        assertThat(errors).hasSize(1);
    }
}
