package net.ofatech.helixcore.domain.model.world;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HomeNearTest {

    @Test
    void nearCountsFromTheEdgeOfTheHouseInItsOwnWorld() {
        Home home = new Home(new UUID(0, 1), "world", 100, 60, 100, 5, Set.of(), Set.of(), 1, 1, Map.of());

        assertThat(home.near(new Home.Spot("world", 137, 60, 100), 32)).isTrue();
        assertThat(home.near(new Home.Spot("world", 138, 60, 100), 32)).isFalse();
        assertThat(home.near(new Home.Spot("world", 100, 60, 62), 32)).isFalse();
        assertThat(home.near(new Home.Spot("other", 100, 60, 100), 32)).isFalse();
    }
}
