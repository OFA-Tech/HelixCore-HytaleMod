package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FrozenTest {

    private static final UUID ANA = UUID.randomUUID();
    private static final UUID BO = UUID.randomUUID();

    private final List<UUID> server = new ArrayList<>();
    private final List<UUID> released = new ArrayList<>();
    private final List<UUID> taken = new ArrayList<>();
    private final Frozen frozen = new Frozen(() -> List.copyOf(server), released::add, taken::add);

    @Test
    void holdsWhoeverTheServerHasFrozenAtTheLastRead() {
        server.add(ANA);
        frozen.read();

        assertThat(frozen.holds(ANA)).isTrue();
        assertThat(frozen.holds(BO)).isFalse();
    }

    @Test
    void aPlayerIsToldOfOnceWhenTheyAreFrozen() {
        server.add(ANA);
        frozen.read();
        server.add(BO);
        frozen.read();

        assertThat(taken).containsExactly(ANA, BO);
    }

    @Test
    void onlyAPlayerWhoWasUnfrozenIsGivenTheirMovementBack() {
        server.addAll(List.of(ANA, BO));
        frozen.read();
        server.remove(ANA);

        frozen.read();
        frozen.read();

        assertThat(released).containsExactly(ANA);
        assertThat(frozen.holds(ANA)).isFalse();
        assertThat(frozen.holds(BO)).isTrue();
    }
}
