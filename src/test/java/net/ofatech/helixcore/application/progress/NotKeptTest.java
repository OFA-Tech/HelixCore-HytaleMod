package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.progress.Offer;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class NotKeptTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());

    private final List<String> taken = new ArrayList<>();
    private boolean kept;

    private final Energy energy = new Energy() {
        @Override
        public double available(PlayerId player, String resource) {
            return 100;
        }

        @Override
        public boolean spend(PlayerId player, String resource, double amount) {
            taken.add(resource);
            return true;
        }
    };

    @Test
    void theShopTakesNothingWhileTheBuyersProgressIsNotKept() {
        List<String> given = new ArrayList<>();
        ShopService shop = new ShopService(
                TestTables.fresh(), energy, (player, actions) -> given.add("items"), (player, signal) -> {});
        shop.saveable(player -> kept);
        shop.register(
                new Offer("demo:potion", "Potion", new Cost("gold", 50), List.of(new Action.GiveItem("Potion", 1))));

        var refused = shop.buy(ANA, "demo:potion");

        assertThat(refused.isSuccess()).isFalse();
        assertThat(refused.error().code()).isEqualTo("Shop.NotSaved");
        assertThat(taken).isEmpty();
        assertThat(given).isEmpty();

        kept = true;
        assertThat(shop.buy(ANA, "demo:potion").isSuccess()).isTrue();
        assertThat(given).containsExactly("items");
    }

    @Test
    void aJourneyWithAFeeIsNotSoldWhileProgressIsNotKeptAndAFreeOneStillIs() {
        List<String> sent = new ArrayList<>();
        TravelService travel = new TravelService(
                TestTables.fresh(),
                new StateStore<Waypoint.State>() {
                    private Waypoint.State state = Waypoint.State.EMPTY;

                    @Override
                    public Waypoint.State load(PlayerId player) {
                        return state;
                    }

                    @Override
                    public void save(PlayerId player, Waypoint.State next) {
                        state = next;
                    }
                },
                (player, to) -> sent.add(to.id()),
                energy,
                (player, signal) -> {},
                (player, title, body) -> {});
        travel.saveable(player -> kept);
        travel.register(new Waypoint("town", "Town", "", 0, 0, 0, Optional.of(new Cost("gold", 5)), false));
        travel.register(new Waypoint("cave", "Cave", "", 0, 0, 0, Optional.empty(), false));
        travel.discover(ANA, "town");
        travel.discover(ANA, "cave");

        var refused = travel.travel(ANA, "town");

        assertThat(refused.isSuccess()).isFalse();
        assertThat(refused.error().code()).isEqualTo("Travel.NotSaved");
        assertThat(taken).isEmpty();
        assertThat(sent).isEmpty();
        assertThat(travel.travel(ANA, "cave").isSuccess()).isTrue();

        kept = true;
        assertThat(travel.travel(ANA, "town").isSuccess()).isTrue();
        assertThat(taken).containsExactly("gold");
    }
}
