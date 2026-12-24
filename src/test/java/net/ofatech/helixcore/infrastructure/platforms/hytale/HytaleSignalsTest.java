package net.ofatech.helixcore.infrastructure.platforms.hytale;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HytaleSignalsTest {

    @Test
    void oneHalfOfABlowThatFailsIsLoggedOnceAndStopsNotTheOther() {
        List<String> logged = new ArrayList<>();
        List<String> heard = new ArrayList<>();
        Set<String> failed = new HashSet<>();

        for (int blow = 0; blow < 3; blow++) {
            HytaleSignals.half(
                    "hit",
                    () -> {
                        throw new NoSuchMethodError("moved");
                    },
                    failed,
                    (message, error) -> logged.add(message));
            HytaleSignals.half("hurt", () -> heard.add("hurt"), failed, (message, error) -> logged.add(message));
        }

        assertThat(heard).hasSize(3);
        assertThat(logged).singleElement().asString().contains("hit");
    }
}
