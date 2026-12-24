package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CreatureSavesTest {

    private static final UUID WOLF = new UUID(0, 1);
    private static final UUID BEAR = new UUID(0, 2);

    @Test
    void aDamagedCreatureIsReportedOnce() {
        List<String> errors = new ArrayList<>();
        CreatureSaves saves = new CreatureSaves((message, cause) -> errors.add(message));

        assertThat(saves.read(WOLF, "[]").readable()).isFalse();
        assertThat(saves.read(WOLF, "[]").readable()).isFalse();
        saves.read(BEAR, "[]");
        saves.read(BEAR, "");

        assertThat(errors).hasSize(2);
        assertThat(errors.get(0)).contains(WOLF.toString());
        assertThat(errors.get(1)).contains(BEAR.toString());
    }
}
