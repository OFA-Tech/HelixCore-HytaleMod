package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Cells;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.CellStore;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.TribeLand;
import org.junit.jupiter.api.Test;

class FoundingTest {

    private static final long SEED = 42;
    private static final String WORLD = "default";

    private TribeRules rules = TribeRules.standard();

    private Cells file = Cells.NONE;
    private boolean cellsFull;
    private boolean cellsBroken;
    private final List<Camp> camps = new ArrayList<>();

    private boolean loaded = true;
    private Boolean claimed = false;
    private int spawnX = 100_000;
    private TribeLand.Survey survey = new TribeLand.Survey(70, true, true, false, 5);
    private final List<Plant> wild = new ArrayList<>();
    private int room = 100;
    private final List<UUID> reserved = new ArrayList<>();
    private final List<String> order = new ArrayList<>();

    private final CellStore cellStore = new CellStore() {
        @Override
        public Optional<Cells> load() {
            return cellsBroken ? Optional.empty() : Optional.of(file);
        }

        @Override
        public boolean save(Cells cells) {
            if (!cellsFull) {
                file = cells;
                order.add("cells " + cells.decided().size());
            }
            return !cellsFull;
        }
    };

    private final CampStore campStore = new CampStore() {
        @Override
        public List<Camp> load() {
            return List.copyOf(camps);
        }

        @Override
        public boolean save(Camp camp) {
            order.add("camp");
            camps.removeIf(c -> c.id().equals(camp.id()));
            camps.add(camp);
            return true;
        }

        @Override
        public boolean delete(UUID id) {
            return camps.removeIf(c -> c.id().equals(id));
        }
    };

    private final TribeLand land = new TribeLand() {
        @Override
        public Optional<List<Plant>> plants(String world, int x, int z) {
            return loaded ? Optional.of(List.copyOf(wild)) : Optional.empty();
        }

        @Override
        public Optional<Survey> survey(String world, int x, int z) {
            return loaded ? Optional.of(survey) : Optional.empty();
        }

        @Override
        public Optional<Boolean> claimed(BlockSpot at, int margin) {
            return Optional.ofNullable(claimed);
        }

        @Override
        public Optional<BlockSpot> spawn(String world) {
            return Optional.of(new BlockSpot(world, spawnX, 64, 0));
        }
    };

    private final Settlers settlers = new Settlers() {
        @Override
        public Optional<List<UUID>> reserve(int count) {
            if (count > room) {
                return Optional.empty();
            }
            List<UUID> ids = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                ids.add(new UUID(1, reserved.size() + i));
            }
            reserved.addAll(ids);
            room -= count;
            return Optional.of(ids);
        }

        @Override
        public boolean settle(List<UUID> ids, Camp camp) {
            order.add("members");
            return true;
        }

        @Override
        public void release(List<UUID> ids) {
            reserved.removeAll(ids);
            room += ids.size();
        }

        @Override
        public boolean delete(List<UUID> ids) {
            return true;
        }
    };

    private Founding founding() {
        return new Founding(cellStore, campStore, land, settlers, () -> rules);
    }

    // The column of the spot the seed picks for a cell.
    private static int[] column(int cellX) {
        int[] spot = Founding.spot(SEED, WORLD, cellX, 0, TribeRules.standard().apart());
        return new int[] {Math.floorDiv(spot[0], 32), Math.floorDiv(spot[1], 32)};
    }

    private void generate(Founding founding, int cellX) {
        founding.generated(WORLD, SEED, column(cellX)[0], column(cellX)[1]);
    }

    private static void generateIn(Founding founding, String world) {
        int[] spot = Founding.spot(SEED, world, 0, 0, 200);
        founding.generated(world, SEED, Math.floorDiv(spot[0], 32), Math.floorDiv(spot[1], 32));
    }

    private Founding generated() {
        Founding founding = founding();
        generate(founding, 0);
        return founding;
    }

    @Test
    void aSeedPicksOneSpotPerCellTheSameEveryTime() {
        int[] spot = Founding.spot(SEED, WORLD, 2, -3, 200);

        assertThat(Founding.spot(SEED, WORLD, 2, -3, 200)).isEqualTo(spot);
        assertThat(spot[0]).isBetween(400, 599);
        assertThat(spot[1]).isBetween(-600, -401);
        assertThat(Founding.spot(SEED + 1, WORLD, 2, -3, 200)).isNotEqualTo(spot);
    }

    @Test
    void newLandFoundsOneCampWithItsChiefAndSavesTheCellFirst() {
        generated().attempt(WORLD);

        assertThat(camps).singleElement().satisfies(camp -> {
            assertThat(camp.members()).extracting(m -> m.rank()).containsExactly("chief", "worker", "worker", "worker");
            assertThat(camp.centre().y()).isEqualTo(70);
        });
        assertThat(order).containsSubsequence("cells 1", "members", "camp");
        assertThat(file.waiting()).isEmpty();
    }

    @Test
    void theSameLandNeverFoundsTwice() {
        Founding founding = generated();
        founding.attempt(WORLD);
        camps.clear();

        generate(founding, 0);
        founding.attempt(WORLD);
        Founding after = founding();
        generate(after, 0);
        after.attempt(WORLD);

        assertThat(camps).isEmpty();
    }

    @Test
    void landThatWasNotGeneratedGetsNothing() {
        founding().attempt(WORLD);

        assertThat(camps).isEmpty();
    }

    @Test
    void aCellWhoseSurroundingsCannotBeReadWaitsAcrossARestartAndFoundsOnce() {
        wild.add(new Plant(new BlockSpot(WORLD, 1, 70, 1), "Plant_Grass_Lush"));
        loaded = true;
        claimed = null;
        generated().attempt(WORLD);
        assertThat(camps).isEmpty();
        assertThat(file.decided()).isEmpty();
        assertThat(file.waiting()).hasSize(1);

        claimed = false;
        wild.clear();
        Founding after = founding();
        after.attempt(WORLD);
        after.attempt(WORLD);

        // The plants are the ones written down when the land was new.
        assertThat(camps)
                .singleElement()
                .satisfies(camp -> assertThat(camp.plants()).hasSize(1));
    }

    @Test
    void plantsNotWrittenDownBeforeARestartAreNeverRead() {
        loaded = false;
        generated().attempt(WORLD);

        loaded = true;
        wild.add(new Plant(new BlockSpot(WORLD, 1, 70, 1), "Plant_Flower_Common_Red"));
        founding().attempt(WORLD);

        assertThat(camps)
                .singleElement()
                .satisfies(camp -> assertThat(camp.plants()).isEmpty());
    }

    private void decidedWithoutACamp(String why) {
        order.clear();
        file = Cells.NONE;
        camps.removeIf(c -> c.centre().x() != -9);
        generated().attempt(WORLD);

        assertThat(camps).as(why).isEmpty();
        assertThat(file.decided()).as(why).hasSize(1);
        assertThat(reserved).as(why).isEmpty();
    }

    @Test
    void eachRealRefusalDecidesTheCell() {
        TribeLand.Survey good = survey;
        survey = new TribeLand.Survey(70, false, true, false, 5);
        decidedWithoutACamp("no soil");
        survey = new TribeLand.Survey(70, true, false, false, 5);
        decidedWithoutACamp("not flat");
        survey = new TribeLand.Survey(70, true, true, true, 5);
        decidedWithoutACamp("water");
        survey = new TribeLand.Survey(70, true, true, false, 2);
        decidedWithoutACamp("too few trees");
        survey = good;
        claimed = true;
        decidedWithoutACamp("claim or home");
        claimed = false;
        room = 3;
        decidedWithoutACamp("no room for all of them");
        room = 100;
        int[] spot = Founding.spot(SEED, WORLD, 0, 0, 200);
        spawnX = spot[0];
        assertThat(spot[1]).isLessThan(200);
        rules = rules.withSpawnGap(200);
        decidedWithoutACamp("by the spawn point");
    }

    @Test
    void aCampTooNearAnotherOrOverTheLimitIsRefused() {
        int[] spot = Founding.spot(SEED, WORLD, 0, 0, 200);
        camps.add(Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(WORLD, spot[0] + 199, 70, spot[1])));
        generated().attempt(WORLD);
        assertThat(camps).hasSize(1);

        camps.clear();
        file = Cells.NONE;
        rules = rules.withCampLimit(1);
        camps.add(Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(WORLD, -9000, 70, 0)));
        generated().attempt(WORLD);
        assertThat(camps).hasSize(1);
        assertThat(file.decided()).hasSize(1);
    }

    @Test
    void otherWorldsInstancesAndNewCampsOffNoteNothing() {
        Founding founding = founding();
        generateIn(founding, "nether");
        rules = rules.withWorlds(Set.of(WORLD, "instance-dungeon"));
        generateIn(founding, "instance-dungeon");
        rules = rules.withNewCamps(false);
        generate(founding, 0);

        assertThat(file).isEqualTo(Cells.NONE);
    }

    @Test
    void nothingIsFoundedWhenTheCellsCannotBeSavedOrRead() {
        Founding founding = generated();
        cellsFull = true;
        founding.attempt(WORLD);
        assertThat(camps).isEmpty();
        assertThat(reserved).isEmpty();

        cellsFull = false;
        founding.attempt(WORLD);
        assertThat(camps).hasSize(1);

        camps.clear();
        cellsBroken = true;
        Founding broken = founding();
        generate(broken, 1);
        broken.attempt(WORLD);
        assertThat(camps).isEmpty();
    }
}
