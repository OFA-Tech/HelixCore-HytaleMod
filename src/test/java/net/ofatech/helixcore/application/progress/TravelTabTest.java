package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.hud.HubSession;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class TravelTabTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void aFoundPlaceHasAGoButtonAndAnotherIsLocked() {
        Map<PlayerId, Waypoint.State> saved = new HashMap<>();
        TravelService travel = new TravelService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public Waypoint.State load(PlayerId player) {
                        return saved.getOrDefault(player, Waypoint.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Waypoint.State state) {
                        saved.put(player, state);
                    }
                },
                (player, to) -> true,
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 0;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return true;
                    }
                },
                (player, signal) -> {},
                (player, title, body) -> {});
        travel.register(new Waypoint("town", "Town", "", 0, 0, 0, Optional.empty(), false));
        travel.register(new Waypoint("cave", "Cave", "", 0, 0, 0, Optional.empty(), false));
        travel.discover(ANA, "town");

        assertThat(HubTabs.travel(travel).page(ANA).cards())
                .extracting(
                        HubSession.Card::title,
                        HubSession.Card::button,
                        HubSession.Card::action,
                        HubSession.Card::mark,
                        HubSession.Card::note)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("Town", "Go", "go|town", HubSession.Mark.PLAIN, ""),
                        org.assertj.core.groups.Tuple.tuple("Cave", "", "", HubSession.Mark.LOCKED, "Not found yet"));
    }
}
