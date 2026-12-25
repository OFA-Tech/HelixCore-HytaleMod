package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.progress.TravelService;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** Mixes that are weaker or stronger, and places that are somebody's. */
class ScaleAndWarpTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));

    @Test
    void aMixSaysHowMuchOfEachTraitItsBloodKeeps() {
        Species vampire = new Species("v", "Vampire", Set.of("vampire"));
        Species wolf = new Species("w", "Werewolf", Set.of("werewolf"), List.of(), List.of(), Map.of("fury", 2.0));
        Species hybrid = new Species(
                "h", "Hybrid", Set.of("vampire", "werewolf"), List.of(), List.of(), Map.of("*", 0.5, "fury", 1.5));
        Species mixed = Species.of(Set.of("vampire", "werewolf"), List.of(vampire, wolf, hybrid))
                .orElseThrow();
        assertThat(mixed.scales()).containsEntry("*", 0.5).containsEntry("fury", 3.0);
    }

    @Test
    void aPlaceThatIsSomebodysIsOnlyForThoseTheyWelcome() {
        Map<PlayerId, Waypoint.State> saved = new HashMap<>();
        List<String> sent = new ArrayList<>();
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
                (player, waypoint) -> sent.add(waypoint.id()),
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
        List<Waypoint.Owned> warps = new ArrayList<>(List.of(
                new Waypoint.Owned(new Waypoint("warp:cabin", "cabin", "", 1, 2, 3, Optional.empty(), false), "ana")));
        travel.owned(() -> warps, (owner, player) -> owner.equals("ana") && player.equals(ANA));

        assertThat(travel.registered()).extracting(Waypoint::id).containsExactly("warp:cabin");
        assertThat(travel.travel(ANA, "warp:cabin").isSuccess()).isTrue();
        assertThat(travel.travel(BO, "warp:cabin").isSuccess())
                .as("not welcome")
                .isFalse();
        assertThat(travel.discover(BO, "warp:cabin"))
                .as("it cannot be found, only shared")
                .isFalse();
        assertThat(sent).containsExactly("warp:cabin");

        warps.clear();
        assertThat(travel.travel(ANA, "warp:cabin").isSuccess())
                .as("the warp was removed")
                .isFalse();
    }

    @Test
    void whoIsNoLongerWelcomeAfterPayingDoesNotTravelAndGetsTheFeeBack() {
        boolean[] welcome = {true};
        List<String> sent = new ArrayList<>();
        List<Double> spent = new ArrayList<>();
        TravelService travel = new TravelService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public Waypoint.State load(PlayerId player) {
                        return Waypoint.State.EMPTY;
                    }

                    @Override
                    public void save(PlayerId player, Waypoint.State state) {}
                },
                (player, waypoint) -> sent.add(waypoint.id()),
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 10;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        spent.add(amount);
                        welcome[0] = false; // the owner turns them away while the fee is being taken
                        return true;
                    }
                },
                (player, signal) -> {},
                (player, title, body) -> {});
        travel.owned(
                () -> List.of(new Waypoint.Owned(
                        new Waypoint(
                                "warp:cabin",
                                "cabin",
                                "",
                                1,
                                2,
                                3,
                                Optional.of(new net.ofatech.helixcore.domain.model.ability.Cost("coin", 5)),
                                false),
                        "ana")),
                (owner, player) -> welcome[0]);

        assertThat(travel.travel(BO, "warp:cabin").error().code()).isEqualTo("Travel.NotFound");

        assertThat(sent).isEmpty();
        assertThat(spent).containsExactly(5.0, -5.0);
    }
}
