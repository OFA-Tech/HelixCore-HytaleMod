package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TreeScan;
import net.ofatech.helixcore.domain.ports.TribeLand;
import org.junit.jupiter.api.Test;

class SurveyorTest {

    private static final String WORLD = "default";

    private final Map<BlockSpot, String> blocks = new HashMap<>();
    private int ground = 69;
    private BlockSpot unloaded;
    private BlockSpot placed;
    private boolean unreadableClaims;
    private boolean claimedTrees;
    private int reads;
    private int failsAt;
    private int asked;
    private volatile boolean slow;
    private volatile boolean overlapped;
    private final java.util.concurrent.atomic.AtomicInteger inside = new java.util.concurrent.atomic.AtomicInteger();

    private final TickBudget budget = new TickBudget();

    private final Surveyor surveyor = new Surveyor(
            this::block,
            (world, x, z) -> OptionalInt.of(top(x, z)),
            TreeKind.standard(),
            spot -> {
                asked++;
                return !claimedTrees;
            },
            () -> unreadableClaims,
            () -> 12,
            () -> 2,
            budget);

    private static BlockSpot at(int x, int y, int z) {
        return new BlockSpot(WORLD, x, y, z);
    }

    private TreeScan.Block block(BlockSpot spot) {
        reads++;
        if (reads == failsAt) {
            throw new IllegalStateException("read");
        }
        if (slow) {
            if (inside.incrementAndGet() > 1) {
                overlapped = true;
            }
            Thread.yield();
            inside.decrementAndGet();
        }
        if (spot.equals(unloaded)) {
            return null;
        }
        String id = blocks.getOrDefault(spot, spot.y() <= ground ? "Soil_Grass" : "Empty");
        return new TreeScan.Block(id, spot.equals(placed));
    }

    private int top(int x, int z) {
        return blocks.keySet().stream()
                .filter(s -> s.x() == x && s.z() == z && !blocks.get(s).equals("Empty"))
                .mapToInt(BlockSpot::y)
                .max()
                .orElse(ground);
    }

    private void oak(int x, int z) {
        for (int y = 70; y <= 73; y++) {
            blocks.put(at(x, y, z), "Wood_Oak_Trunk");
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                blocks.put(at(x + dx, 74, z + dz), "Plant_Leaves_Oak");
            }
        }
    }

    private TribeLand.Survey survey() {
        for (int tick = 0; tick < 1000; tick++) {
            tick(WORLD);
            int before = reads;
            Optional<TribeLand.Survey> survey = surveyor.survey(WORLD, 0, 0);
            // A column already begun is finished, and a tree already begun takes what is left.
            assertThat(reads - before).isLessThanOrEqualTo(TickBudget.READS + Surveyor.DEEPEST);
            if (survey.isPresent()) {
                return survey.get();
            }
        }
        throw new AssertionError("never done");
    }

    @Test
    void goodLandWithTreesIsSurveyedOverSeveralTicks() {
        oak(0, -8);
        oak(0, 8);
        tick(WORLD);
        assertThat(surveyor.survey(WORLD, 0, 0)).isEmpty();

        assertThat(survey()).isEqualTo(new TribeLand.Survey(70, true, true, false, 2));
    }

    @Test
    void aSurveyBegunForANarrowerHutStartsAgainForAWiderOne() {
        int[] first = Surveyor.plots(10).get(0);
        blocks.put(at(first[0], 70, first[1]), "Fluid");
        tick(WORLD);
        assertThat(surveyor.survey(WORLD, 0, 0)).isEmpty();

        Optional<TribeLand.Survey> done = Optional.empty();
        for (int i = 0; i < 1000 && done.isEmpty(); i++) {
            tick(WORLD);
            done = surveyor.survey(WORLD, 0, 0, 10);
        }

        assertThat(done.orElseThrow().water()).isTrue();
    }

    @Test
    void oneTickIsSharedByAllCells() {
        tick(WORLD);
        surveyor.survey(WORLD, 0, 0);
        int before = reads;

        assertThat(surveyor.survey(WORLD, 1000, 0)).isEmpty();
        assertThat(reads).isEqualTo(before);
    }

    @Test
    void landWithoutTreesEnoughSaysHowFewItHas() {
        oak(0, 8);

        assertThat(survey().trees()).isEqualTo(1);
    }

    @Test
    void aTreeInAClaimIsNotCounted() {
        oak(0, -8);
        oak(0, 8);
        claimedTrees = true;

        assertThat(survey().trees()).isZero();
    }

    @Test
    void theRockyTheUnevenAndTheWetAreSaid() {
        blocks.put(at(7, 69, 0), "Rock_Stone");
        assertThat(survey().soil()).isFalse();

        blocks.clear();
        blocks.put(at(-7, 70, 0), "Soil_Grass");
        assertThat(survey().flat()).isFalse();

        blocks.clear();
        blocks.put(at(7, 70, 0), "Fluid");
        assertThat(survey().water()).isTrue();
    }

    @Test
    void aRoughLookTakesAOneBlockStepAsFlatAndCountsNoTrees() {
        blocks.put(at(-7, 70, 0), "Soil_Grass");
        oak(0, 8);

        assertThat(rough()).isEqualTo(new TribeLand.Survey(70, true, true, false, 0));
        blocks.put(at(-7, 71, 0), "Soil_Grass");
        assertThat(rough().flat()).isFalse();
    }

    private TribeLand.Survey rough() {
        for (int tick = 0; tick < 1000; tick++) {
            tick(WORLD);
            Optional<TribeLand.Survey> survey = surveyor.survey(WORLD, 0, 0, 5, true);
            if (survey.isPresent()) {
                return survey.get();
            }
        }
        throw new AssertionError("never done");
    }

    @Test
    void anUnreadableBlockOrUnreadableClaimsGiveNoAnswer() {
        oak(0, -8);
        oak(0, 8);
        unloaded = at(0, 70, -8);
        for (int tick = 0; tick < 100; tick++) {
            tick(WORLD);
            assertThat(surveyor.survey(WORLD, 0, 0)).isEmpty();
        }

        unloaded = null;
        unreadableClaims = true;
        tick(WORLD);
        assertThat(surveyor.survey(WORLD, 0, 0)).isEmpty();

        unreadableClaims = false;
        assertThat(survey().trees()).isEqualTo(2);
    }

    @Test
    void theWildPlantsOfBothPlotsAreListedAndNothingElse() {
        blocks.put(at(3, 70, 0), "Plant_Grass_Lush");
        blocks.put(at(-11, 70, 4), "Plant_Flower_Common_Red");
        blocks.put(at(7, 70, 0), "Plant_Sapling_Oak");
        // Five from the middle of a plot, as far as the tent reaches, and one past that.
        blocks.put(at(2, 70, 0), "Plant_Grass_Lush");
        blocks.put(at(1, 70, 0), "Plant_Grass_Lush");
        tick(WORLD);

        assertThat(surveyor.plants(WORLD, 0, 0))
                .hasValueSatisfying(plants -> assertThat(plants)
                        .containsExactlyInAnyOrder(
                                new Plant(at(3, 70, 0), "Plant_Grass_Lush"),
                                new Plant(at(2, 70, 0), "Plant_Grass_Lush"),
                                new Plant(at(-11, 70, 4), "Plant_Flower_Common_Red")));
    }

    @Test
    void plantsWaitForTheWholeOfBothPlots() {
        unloaded = at(-7, 70, 0);
        tick(WORLD);
        assertThat(surveyor.plants(WORLD, 0, 0)).isEmpty();

        unloaded = null;
        wait(Surveyor.WAIT);
        assertThat(surveyor.plants(WORLD, 0, 0)).contains(List.of());
    }

    @Test
    void aWiderDesignNeedsMoreOfTheLandAndAHalfDoneLookStartsAgain() {
        // Far enough out to lie on a plot of reach 10 and on none of the tent's.
        blocks.put(at(18, 70, 0), "Plant_Grass_Lush");
        oak(0, -20);
        oak(0, 20);
        assertThat(survey().trees()).isZero();

        tick(WORLD);
        surveyor.survey(WORLD, 1000, 0, 5);
        unloaded = at(1018, 70, 0);
        Optional<TribeLand.Survey> wide = Optional.empty();
        for (int i = 0; i < 200; i++) {
            tick(WORLD);
            wide = surveyor.survey(WORLD, 1000, 0, 10);
            assertThat(wide).isEmpty();
        }
    }

    private void wait(int ticks) {
        for (int i = 0; i < ticks; i++) {
            tick(WORLD);
        }
    }

    @Test
    void aCellThatCannotBeReadWaitsAndLeavesTheReadsToOthers() {
        oak(1000, -8);
        oak(1000, 8);
        unloaded = at(0, 70, -8);
        Optional<TribeLand.Survey> good = Optional.empty();
        int badReads = 0;
        for (int tick = 0; tick < Surveyor.WAIT; tick++) {
            tick(WORLD);
            int before = reads;
            assertThat(surveyor.survey(WORLD, 0, 0)).isEmpty();
            badReads += surveyor.stuck(WORLD, 0, 0) ? reads - before : 0;
            if (good.isEmpty()) {
                good = surveyor.survey(WORLD, 1000, 0);
            }
        }

        assertThat(good).contains(new TribeLand.Survey(70, true, true, false, 2));
        assertThat(surveyor.stuck(WORLD, 0, 0)).isTrue();
        assertThat(surveyor.stuck(WORLD, 1000, 0)).isFalse();
        assertThat(badReads).as("reads once it is known to be stuck").isLessThanOrEqualTo(TickBudget.READS);
        int before = reads;
        tick(WORLD);
        surveyor.survey(WORLD, 0, 0);
        assertThat(reads).isEqualTo(before);
    }

    // Reads both hut plots, then stops in the look for trees.
    private void halfLook() {
        oak(0, -8);
        oak(0, 8);
        tick(WORLD);
        assertThat(surveyor.survey(WORLD, 0, 0)).isEmpty();
    }

    @Test
    void aBlockPlacedOnAPlotAlreadyReadStopsTheFounding() {
        halfLook();
        blocks.put(at(7, 70, 0), "Rock_Stone");

        assertThat(survey().soil()).isFalse();
    }

    @Test
    void aHandPlacedTrunkOnAPlotStopsTheFounding() {
        halfLook();
        blocks.put(at(7, 70, 0), "Wood_Oak_Trunk");
        placed = at(7, 70, 0);

        assertThat(survey().soil()).isFalse();
    }

    @Test
    void aLookLeftForLongStartsAgain() {
        oak(0, -8);
        oak(0, 8);
        tick(WORLD);
        surveyor.survey(WORLD, 0, 0);
        int first = reads;
        wait(Surveyor.STALE + 1);
        int before = reads;
        surveyor.survey(WORLD, 0, 0);

        assertThat(reads - before).as("the same columns again").isEqualTo(first);
    }

    @Test
    void aDecidedCellKeepsNothing() {
        halfLook();
        unloaded = at(1007, 70, 0);
        tick(WORLD);
        surveyor.plants(WORLD, 1000, 0);
        assertThat(surveyor.looks()).isEqualTo(2);

        surveyor.forget(WORLD, 0, 0);
        surveyor.forget(WORLD, 1000, 0);

        assertThat(surveyor.looks()).isZero();
    }

    @Test
    void eachWorldHasItsOwnReadsAndTwoThreadsNeverLookAtOnce() throws InterruptedException {
        tick("other");
        tick(WORLD);
        surveyor.survey(WORLD, 0, 0);
        int before = reads;
        surveyor.survey("other", 0, 0);
        assertThat(reads).isGreaterThan(before);

        slow = true;
        List<Thread> threads = new java.util.ArrayList<>();
        for (String world : List.of(WORLD, "other")) {
            threads.add(new Thread(() -> {
                for (int i = 0; i < 20; i++) {
                    tick(world);
                    surveyor.survey(world, 500, 0);
                }
            }));
        }
        threads.forEach(Thread::start);
        for (Thread thread : threads) {
            thread.join();
        }
        assertThat(overlapped).isFalse();
    }

    @Test
    void claimAndHomeQuestionsCountAgainstTheReads() {
        // One trunk under a crown of more wood than a tick has reads.
        for (int y = 70; y <= 73; y++) {
            blocks.put(at(0, y, -8), "Wood_Oak_Trunk");
        }
        for (int x = -3; x <= 3; x++) {
            for (int z = -10; z <= -6; z++) {
                for (int y = 74; y <= 110; y++) {
                    blocks.put(at(x, y, z), "Wood_Oak_Trunk");
                }
                blocks.put(at(x, 111, z), "Plant_Leaves_Oak");
            }
        }
        for (int tick = 0; tick < 1000; tick++) {
            tick(WORLD);
            int before = reads + asked;
            if (surveyor.survey(WORLD, 0, 0).isPresent()) {
                break;
            }
            assertThat(reads + asked - before).isLessThanOrEqualTo(TickBudget.READS + Surveyor.DEEPEST);
        }
        assertThat(asked).isGreaterThan(TickBudget.READS);
    }

    private void tick(String world) {
        budget.tick(world);
        surveyor.tick(world);
    }

    @Test
    void treeSearchAndSurveyShareOneTickAndBothGetOn() {
        var trees = new CampTrees(
                this::block,
                (world, x, z) -> OptionalInt.of(top(x, z)),
                kind -> TreeKind.standard(),
                spot -> true,
                () -> false,
                List::of,
                () -> 48,
                budget);
        Camp camp = Camp.founded(java.util.UUID.randomUUID(), "trork", "trork", at(0, 70, 0));
        oak(0, -8);
        oak(0, 8);
        boolean found = false;
        boolean surveyed = false;
        for (int tick = 0; tick < 2000 && !(found && surveyed); tick++) {
            tick(WORLD);
            trees.tick(WORLD);
            int before = reads;
            found |= trees.find(camp).isPresent();
            int searched = reads - before;
            surveyed |= surveyor.survey(WORLD, 0, 0).isPresent();
            assertThat(reads - before).isLessThanOrEqualTo(TickBudget.READS + 2 * Surveyor.DEEPEST);
            if (tick > 0 && !surveyed) {
                assertThat(reads - before - searched).as("the survey's reads").isPositive();
            }
        }
        assertThat(found).isTrue();
        assertThat(surveyed).isTrue();
    }

    @Test
    void lookupsOfBlocksReadBeforeCountAgainstTheTickToo() {
        oak(0, -8);
        int cached = 0;
        for (int tick = 0; tick < 1000; tick++) {
            tick(WORLD);
            if (surveyor.survey(WORLD, 0, 0).isPresent()) {
                break;
            }
            // Only the survey asks here, so this is what it left of the tick.
            TickBudget.Grant left = budget.take(WORLD, TickBudget.User.SURVEY);
            cached = Math.max(cached, (TickBudget.LOOKS - left.looks) - (TickBudget.READS - left.reads));
            budget.spent(WORLD, TickBudget.User.SURVEY, left);
        }

        assertThat(cached).isPositive();
    }

    @Test
    void aReadThatThrowsGivesTheGrantBackWithWhatWasReadCharged() {
        oak(0, -8);
        tick(WORLD);
        failsAt = 8;

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> surveyor.survey(WORLD, 0, 0))
                .hasMessage("read");

        assertThat(budget.open()).isZero();
        TickBudget.Grant left = budget.take(WORLD, TickBudget.User.SURVEY);
        assertThat(TickBudget.READS - left.reads).isGreaterThanOrEqualTo(7);
        assertThat(TickBudget.LOOKS - left.looks).isGreaterThanOrEqualTo(7);
    }
}
