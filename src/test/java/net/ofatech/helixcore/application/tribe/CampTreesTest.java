package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Bush;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Piece;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TreeScan;
import net.ofatech.helixcore.domain.ports.CampWoods;
import org.junit.jupiter.api.Test;

class CampTreesTest {

    private static final BlockSpot CENTRE = new BlockSpot("default", 0, 1, 0);
    private static final List<Piece> HUT = List.of(new Piece(0, 0, 0, "Cloth_Trork", 0));

    private final Map<BlockSpot, TreeScan.Block> world = new HashMap<>();
    private final Set<BlockSpot> claimed = new HashSet<>();
    private final Set<String> unloaded = new HashSet<>();
    private final Set<BlockSpot> unreadable = new HashSet<>();
    private boolean claimsUnreadable;
    private int radius = 24;
    private int reads;
    private int asked;
    private int failsAt;
    private final Camp camp = Camp.founded(UUID.randomUUID(), "trork", "trork", CENTRE);

    private final TickBudget budget = new TickBudget();

    private final CampLooks looks = new CampLooks(
            role -> true,
            name -> Optional.of(List.of(new Piece(10, 0, 0, "Cloth_Trork", 0))),
            () -> HUT,
            (message, cause) -> {});

    private final CampTrees trees = new CampTrees(
            spot -> {
                reads++;
                if (reads == failsAt) {
                    throw new IllegalStateException("read");
                }
                return unloaded.contains(column(spot.x(), spot.z())) || unreadable.contains(spot) ? null : at(spot);
            },
            (name, x, z) -> unloaded.contains(column(x, z)) ? OptionalInt.empty() : OptionalInt.of(top(x, z)),
            kind -> kind.equals("trork") ? TreeKind.standard() : List.of(),
            spot -> {
                asked++;
                return !claimed.contains(spot);
            },
            () -> claimsUnreadable,
            looks,
            () -> radius,
            budget);

    private static String column(int x, int z) {
        return x + " " + z;
    }

    private TreeScan.Block at(BlockSpot spot) {
        return spot.y() <= 0
                ? new TreeScan.Block("Soil_Grass", false)
                : world.getOrDefault(spot, new TreeScan.Block("Empty", false));
    }

    private int top(int x, int z) {
        return world.keySet().stream()
                .filter(spot -> spot.x() == x && spot.z() == z)
                .mapToInt(BlockSpot::y)
                .max()
                .orElse(0);
    }

    private void put(int x, int y, int z, String id) {
        world.put(new BlockSpot("default", x, y, z), new TreeScan.Block(id, false));
    }

    // A trunk of four with nine leaves.
    private BlockSpot oak(int x, int z) {
        for (int y = 1; y <= 4; y++) {
            put(x, y, z, "Wood_Oak_Trunk");
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    put(x + dx, 4, z + dz, "Plant_Leaves_Oak");
                }
            }
        }
        put(x, 5, z, "Plant_Leaves_Oak");
        return new BlockSpot("default", x, 1, z);
    }

    private <T> Optional<T> over(int ticks, java.util.function.Supplier<Optional<T>> ask) {
        for (int i = 0; i < ticks; i++) {
            tick("default");
            int before = reads;
            Optional<T> answer = ask.get();
            assertThat(reads - before).isLessThanOrEqualTo(TickBudget.READS + Columns.DEEPEST);
            if (answer.isPresent()) {
                return answer;
            }
        }
        return Optional.empty();
    }

    private Optional<List<CampWoods.Tree>> onPlots() {
        return over(100, () -> trees.onPlots(camp));
    }

    @Test
    void theTreesOnBothPlotsAreToldAndNoOther() {
        BlockSpot east = oak(Hut.middle(CENTRE, 0, 5).x(), 0);
        BlockSpot west = oak(Hut.middle(CENTRE, 1, 5).x(), 2);
        oak(0, 20);

        assertThat(onPlots().orElseThrow()).extracting(CampWoods.Tree::base).containsExactlyInAnyOrder(east, west);
    }

    @Test
    void aTreeOnACornerPlotIsToldOnlyToATown() {
        BlockSpot corner = Hut.middle(CENTRE, 4, 5);
        BlockSpot base = oak(corner.x(), corner.z());
        assertThat(onPlots().orElseThrow()).isEmpty();

        Camp town = camp.grown(camp.growth().toVillage().toTown());

        assertThat(over(100, () -> trees.onPlots(town)).orElseThrow())
                .extracting(CampWoods.Tree::base)
                .containsExactly(base);
    }

    @Test
    void theTreesOnTheWiderPlotsOfAWiderHutAreTold() {
        BlockSpot far = oak(18, 0);
        Camp wide = camp.housed(List.of(new Hut(0, 1, 1, 1, true, "House")), 0, camp.rest());

        assertThat(over(100, () -> trees.onPlots(wide)).orElseThrow())
                .extracting(CampWoods.Tree::base)
                .containsExactly(far);
    }

    @Test
    void berryBushesOnWildSoilAreNotedWhileTreesAreLookedFor() {
        put(9, 1, 3, Bush.BERRY.block());
        put(11, 1, 3, Bush.BERRY.ripe());
        world.put(new BlockSpot("default", 13, 1, 3), new TreeScan.Block(Bush.BERRY.block(), false));
        over(100, () -> Optional.<BlockSpot>empty());
        for (int i = 0; i < 100; i++) {
            tick("default");
            trees.find(camp);
        }

        assertThat(trees.bushes(camp)).contains(new BlockSpot("default", 9, 1, 3), new BlockSpot("default", 11, 1, 3));
    }

    @Test
    void aFelledTreeIsNoLongerListedAndAGrownOneIsSeen() {
        BlockSpot east = oak(7, 0);
        assertThat(onPlots().orElseThrow()).hasSize(1);
        put(east.x(), east.y(), east.z(), "Plant_Sapling_Oak");

        tick("default");
        assertThat(trees.onPlots(camp).orElseThrow()).isEmpty();

        // It grows again: the column is higher, so the old answer no longer holds.
        world.clear();
        assertThat(onPlots().orElseThrow()).isEmpty();
        oak(-7, 0);
        // Seen at once, not only when the answer is next renewed.
        assertThat(over(5, () -> trees.onPlots(camp)).orElseThrow()).hasSize(1);
    }

    @Test
    void unloadedLandOrUnreadableClaimsTellNothing() {
        oak(7, 0);
        unloaded.add(column(-7, 0));
        assertThat(onPlots()).isEmpty();
        unloaded.clear();
        claimsUnreadable = true;
        assertThat(onPlots()).isEmpty();
        assertThat(over(100, () -> trees.find(camp))).isEmpty();
        claimsUnreadable = false;
        assertThat(onPlots().orElseThrow()).hasSize(1);
    }

    @Test
    void aPlotColumnThatCannotBeReadIsNotTakenForOneWithoutATree() {
        BlockSpot base = oak(7, 0);
        unreadable.add(base);

        assertThat(onPlots()).isEmpty();
        unreadable.clear();
        assertThat(onPlots().orElseThrow()).hasSize(1);
    }

    @Test
    void aPlotTreeThatCannotBeReadWholeIsNotTakenForNone() {
        // The last column of the plot, with a leaf past it that only the tree check reads.
        int edge =
                CENTRE.x() + Surveyor.plots().stream().mapToInt(c -> c[0]).max().orElseThrow();
        oak(edge, 0);
        unreadable.add(new BlockSpot("default", edge + 1, 4, 0));

        assertThat(onPlots()).isEmpty();
        unreadable.clear();
        assertThat(onPlots().orElseThrow()).hasSize(1);
    }

    @Test
    void theNearestTreeNotYetRememberedIsFoundAndAClaimedOneIsNot() {
        BlockSpot near = oak(0, 10);
        BlockSpot far = oak(0, -18);

        assertThat(over(200, () -> trees.find(camp))).contains(near);
        Camp knows =
                camp.working(new Camp.Work(camp.work().banked(), camp.work().sinceRound(), List.of(near)));
        assertThat(over(200, () -> trees.find(knows))).contains(far);

        claimed.add(near);
        trees.forget(camp.id());
        assertThat(over(200, () -> trees.find(camp))).contains(far);
    }

    @Test
    void aWholeRingWithoutATreeIsNotSearchedAgainAtOnce() {
        assertThat(over(300, () -> trees.find(camp))).isEmpty();
        oak(0, 10);
        assertThat(over(300, () -> trees.find(camp))).isEmpty();
        for (int i = 0; i < CampTrees.RING_AGAIN; i++) {
            tick("default");
        }
        assertThat(over(300, () -> trees.find(camp))).isPresent();
    }

    @Test
    void aSecondLookGivesTheTreeOrThatThereIsNone() {
        BlockSpot base = oak(0, 10);

        Optional<CampWoods.Tree> seen = over(100, () -> trees.look(camp, base)).orElseThrow();
        assertThat(seen.orElseThrow().sapling()).isEqualTo("Plant_Sapling_Oak");
        assertThat(seen.orElseThrow().cells()).hasSize(13);

        put(1, 2, 10, "Wood_Softwood_Planks");
        assertThat(over(100, () -> trees.look(camp, base))).contains(Optional.empty());
        unloaded.add(column(0, 10));
        assertThat(over(100, () -> trees.look(camp, base))).isEmpty();
    }

    private Camp knowing(BlockSpot... bases) {
        return camp.working(new Camp.Work(camp.work().banked(), camp.work().sinceRound(), List.of(bases)));
    }

    @Test
    void aRememberedTreeIsNotExaminedAgain() {
        Camp knows = knowing(oak(0, 10));

        assertThat(over(300, () -> trees.find(knows))).isEmpty();
        assertThat(asked).isZero();
    }

    @Test
    void aRememberedTreeIsNotFoundAgainThroughItsOtherTrunkColumn() {
        BlockSpot base = oak(-11, 0);
        for (int y = 1; y <= 4; y++) {
            put(-10, y, 0, "Wood_Oak_Trunk");
        }
        assertThat(over(100, () -> trees.look(camp, base)).orElseThrow()).isPresent();

        assertThat(over(300, () -> trees.find(knowing(base)))).isEmpty();
    }

    @Test
    void manySecondLooksShareOneTicksReads() {
        List<BlockSpot> bases = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            bases.add(oak(i * 10, 10));
        }
        tick("default");
        bases.forEach(base -> trees.look(camp, base));

        assertThat(reads).isLessThanOrEqualTo(TickBudget.READS + Columns.DEEPEST);
    }

    private void tick(String world) {
        budget.tick(world);
        trees.tick(world);
    }

    @Test
    void theSearchsLookupsOfBlocksReadBeforeCountToo() {
        oak(2, 0);
        int cached = 0;
        for (int tick = 0; tick < 20; tick++) {
            tick("default");
            trees.find(camp);
            // Only the search asks here, so this is what it left of the tick.
            TickBudget.Grant left = budget.take("default", TickBudget.User.TREES);
            cached = Math.max(cached, (TickBudget.LOOKS - left.looks) - (TickBudget.READS - left.reads));
            budget.spent("default", TickBudget.User.TREES, left);
        }

        assertThat(cached).isPositive();
    }

    @Test
    void whatTheSurveyUsedIsGoneForTheSearch() {
        BlockSpot base = oak(2, 0);
        // All the reads gone, then all the looks: either one stops the search.
        for (boolean reads : new boolean[] {true, false}) {
            tick("default");
            tick("default");
            TickBudget.Grant survey = budget.take("default", TickBudget.User.SURVEY);
            survey.reads = reads ? 0 : survey.reads;
            survey.looks = reads ? survey.looks : 0;
            budget.spent("default", TickBudget.User.SURVEY, survey);

            assertThat(trees.find(camp)).isEmpty();
            assertThat(trees.look(camp, base)).isEmpty();
        }

        assertThat(reads).isZero();
    }

    @Test
    void aReadThatThrowsGivesTheGrantBackWithWhatWasReadCharged() {
        BlockSpot base = oak(Hut.middle(CENTRE, 0, 5).x(), 0);
        List<java.util.function.Supplier<Object>> work =
                List.of(() -> trees.find(camp), () -> trees.look(camp, base), () -> trees.onPlots(camp));
        for (var ask : work) {
            tick("default");
            tick("default");
            int before = reads;
            failsAt = reads + 8;

            org.assertj.core.api.Assertions.assertThatThrownBy(ask::get).hasMessage("read");

            assertThat(budget.open()).isZero();
            TickBudget.Grant left = budget.take("default", TickBudget.User.TREES);
            assertThat(TickBudget.READS - left.reads).isGreaterThanOrEqualTo(reads - before - 1);
            assertThat(TickBudget.LOOKS - left.looks).isGreaterThanOrEqualTo(reads - before - 1);
            budget.spent("default", TickBudget.User.TREES, left);
        }
    }

    @Test
    void aCampCutsOnlyTheTreesOfItsOwnKind() {
        oak(0, 10);
        Camp other = Camp.founded(UUID.randomUUID(), "mymod:kobold", "trork", CENTRE);

        assertThat(over(300, () -> trees.find(other))).isEmpty();
        assertThat(over(300, () -> trees.find(camp))).isPresent();
    }
}
