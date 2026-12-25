package net.ofatech.helixcore.application.world;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import org.junit.jupiter.api.Test;

/** What the game adapter is asked about a house and its townsperson, and what is made of its answers. */
class HousesTest {

    private static final UUID BO = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private final Map<Long, Integer> blocks = new HashMap<>();
    private final Map<UUID, Optional<double[]>> here = new HashMap<>();
    private final List<String> done = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final List<Runnable> later = new ArrayList<>();
    private boolean loaded = true;
    private boolean broken;

    private final Houses<String> houses = new Houses<>(
            new Houses.Land<String>() {
                @Override
                public String world(String name) {
                    return loaded ? name : null;
                }

                @Override
                public int air() {
                    return 0;
                }

                @Override
                public int block(String world, int x, int y, int z) {
                    return blocks.getOrDefault(Home.key(x, y, z), 0);
                }

                @Override
                public String id(int block) {
                    return block == 1 ? "stone" : null;
                }

                @Override
                public Optional<UUID> spawn(String world, String role, double x, double y, double z) {
                    check();
                    done.add("spawn " + role + " " + x + " " + y + " " + z);
                    return Optional.of(BO);
                }

                @Override
                public boolean exists(String world, UUID entity) {
                    check();
                    return here.containsKey(entity);
                }

                @Override
                public Optional<double[]> at(String world, UUID entity) {
                    return here.get(entity);
                }

                @Override
                public void move(String world, UUID entity, double x, double y, double z) {
                    done.add("move " + x + " " + y + " " + z);
                }

                @Override
                public void later(String world, Runnable task) {
                    later.add(task);
                }

                @Override
                public void remove(String world, UUID entity) {
                    check();
                    done.add("remove");
                }
            },
            (what, failure) -> errors.add(what));

    private void check() {
        if (broken) {
            throw new IllegalStateException("broken");
        }
    }

    private final HomeRules rules = HomeRules.DEFAULT;

    @Test
    void airIsFollowedAndABlockTheGameDoesNotNameStillStops() {
        // Two cells of air walled in on every side: nine by stone, one by a block with no name, which is not counted.
        for (int x = 0; x <= 1; x++) {
            blocks.put(Home.key(x, 1, 0), 1);
            blocks.put(Home.key(x, -1, 0), 1);
            blocks.put(Home.key(x, 0, 1), 1);
            blocks.put(Home.key(x, 0, -1), 1);
        }
        blocks.put(Home.key(-1, 0, 0), 1);
        blocks.put(Home.key(2, 0, 0), 7);

        HomeRules.Room room = houses.look("w", 0, 0, 0, rules);

        assertThat(room.closed()).isTrue();
        assertThat(room.cells()).containsExactlyInAnyOrder(Home.key(0, 0, 0), Home.key(1, 0, 0));
        assertThat(room.blocks()).containsOnly(Map.entry("stone", 9));
    }

    @Test
    void aWorldThatIsNotThereHasNoRoomAndNobodyToSettle() {
        loaded = false;

        assertThat(houses.look("w", 0, 0, 0, rules).closed()).isFalse();
        assertThat(houses.look("w", 0, 0, 0, rules).cells()).isEmpty();
        assertThat(houses.settle("w", 0, 0, 0, "Kweebec")).isEmpty();
        assertThat(houses.keep("w", 0, 0, 0, BO, 8)).isTrue();
        houses.dismiss("w", BO);
        assertThat(done).isEmpty();
        assertThat(later).isEmpty();
    }

    @Test
    void aTownspersonIsSettledInTheMiddleOfTheBlock() {
        assertThat(houses.settle("w", 2, 3, 4, "Kweebec")).contains(BO);
        assertThat(done).containsExactly("spawn Kweebec 2.5 3.0 4.5");

        broken = true;
        assertThat(houses.settle("w", 2, 3, 4, "Kweebec")).isEmpty();
        assertThat(errors).hasSize(1);
    }

    @Test
    void oneWhoStrayedTooFarIsBroughtBackAndOneNearIsLeft() {
        here.put(BO, Optional.of(new double[] {8.5, 0, 0.5}));
        assertThat(houses.keep("w", 0, 0, 0, BO, 8)).isTrue();
        assertThat(done).isEmpty();

        here.put(BO, Optional.of(new double[] {8.6, 0, 0.5}));
        assertThat(houses.keep("w", 0, 0, 0, BO, 8)).isTrue();
        assertThat(done).containsExactly("move 0.5 0.0 0.5");
    }

    @Test
    void onlyOneWhoIsReallyGoneIsSaidToBeGone() {
        assertThat(houses.keep("w", 0, 0, 0, BO, 8)).isFalse();

        here.put(BO, Optional.empty());
        assertThat(houses.keep("w", 0, 0, 0, BO, 8)).isTrue();

        // Not knowing is not gone: a second townsperson must never be spawned by mistake.
        broken = true;
        assertThat(houses.keep("w", 0, 0, 0, BO, 8)).isTrue();
        assertThat(errors).hasSize(1);
        assertThat(done).isEmpty();
    }

    @Test
    void sendingOneAwayWaitsForTheWorldsThread() {
        houses.dismiss("w", BO);
        assertThat(done).isEmpty();

        later.forEach(Runnable::run);
        assertThat(done).containsExactly("remove");

        broken = true;
        later.forEach(Runnable::run);
        assertThat(errors).hasSize(1);
    }
}
