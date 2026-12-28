package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.ports.FlagStore;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** Flags, standings and conditions that are tied to what the game itself keeps. */
class GameTiesTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void aFlagIsSharedWithTheGameBothWays() {
        Set<String> game = new HashSet<>(Set.of("gate-open"));
        FlagService flags = new FlagService(new FlagStore() {
            @Override
            public Set<String> load() {
                return Set.of();
            }

            @Override
            public void save(Set<String> flags) {}
        });
        flags.game(game::contains, (name, on) -> {
            if (on) {
                game.add(name);
            } else {
                game.remove(name);
            }
        });

        assertThat(flags.has("gate-open")).as("set by the game").isTrue();
        flags.set("boss-dead", true);
        assertThat(game).contains("boss-dead");
        flags.set("boss-dead", false);
        assertThat(game).doesNotContain("boss-dead");
    }

    @Test
    void aStandingThatMovesTellsByHowMuchItReallyMoved() {
        Map<PlayerId, Standing.State> saved = new HashMap<>();
        StandingService standings = new StandingService(TestTables.fresh(), new StateStore<>() {
            @Override
            public Standing.State load(PlayerId player) {
                return saved.getOrDefault(player, new Standing.State(Map.of()));
            }

            @Override
            public void save(PlayerId player, Standing.State state) {
                saved.put(player, state);
            }
        });
        standings.register(new Standing("guard", "Guard", 0, 10, List.of()));
        List<Double> moved = new ArrayList<>();
        standings.onChange((player, id, by) -> moved.add(by));

        standings.add(ANA, "guard", 8);
        standings.add(ANA, "guard", 8);
        standings.add(ANA, "guard", 8);
        assertThat(moved).as("the third did not move it: it was full").containsExactly(8.0, 2.0);
    }

    @Test
    void aWeatherConditionHoldsWhileTheWordIsInTheWeathersName() {
        String[] sky = {"Zone1_Rain_Heavy"};
        PlayerFacts facts = new PlayerFacts() {
            @Override
            public boolean inSunlight(PlayerId player) {
                return false;
            }

            @Override
            public double healthFraction(PlayerId player) {
                return 1;
            }

            @Override
            public boolean night(PlayerId player) {
                return false;
            }

            @Override
            public String weather(PlayerId player) {
                return sky[0];
            }
        };
        assertThat(GeneTrigger.Condition.weather("rain").holds(ANA, facts)).isTrue();
        sky[0] = "Zone1_Sunny";
        assertThat(GeneTrigger.Condition.weather("rain").holds(ANA, facts)).isFalse();
    }

    @Test
    void everyFlagThatIsSetIsListed() {
        FlagService flags = new FlagService(new FlagStore() {
            @Override
            public Set<String> load() {
                return Set.of("boss-dead");
            }

            @Override
            public void save(Set<String> all) {}
        });
        flags.set("age-two", true);

        assertThat(flags.all()).containsExactly("age-two", "boss-dead");
    }
}
