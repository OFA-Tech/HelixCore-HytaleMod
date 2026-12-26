package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Piece;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.TribeGround;
import org.junit.jupiter.api.Test;

class BuilderTest {

    private static final BlockSpot CENTRE = new BlockSpot("default", 0, 70, 0);
    private static final String WOOD = "Wood_Oak_Trunk";
    private static final String WALL = "Cloth_Trork";
    private static final String SAPLING = "Plant_Sapling_Oak";
    private static final String GRASS = "Plant_Grass";

    // Two layers: two walls, then one on top.
    private static final List<Piece> HUT =
            List.of(new Piece(0, 0, 0, WALL, 0), new Piece(1, 0, 0, WALL, 0), new Piece(0, 1, 0, WALL, 0));

    private final Map<BlockSpot, String> blocks = new HashMap<>();
    private final Set<BlockSpot> claimed = new HashSet<>();
    private final Set<BlockSpot> unloaded = new HashSet<>();
    private Camp saved;
    private boolean cannotSave;

    private final TribeGround ground = new TribeGround() {
        @Override
        public Cut cut(BlockSpot at, String block) {
            if (unloaded.contains(at)) {
                return new Cut.Wait();
            }
            if (claimed.contains(at)) {
                return new Cut.Forbidden();
            }
            return blocks.remove(at, block) ? new Cut.Taken(Map.of()) : new Cut.Gone();
        }

        @Override
        public boolean offLimits(BlockSpot at) {
            return claimed.contains(at);
        }

        @Override
        public Optional<String> block(BlockSpot at) {
            return unloaded.contains(at) ? Optional.empty() : Optional.of(blocks.getOrDefault(at, "Empty"));
        }

        @Override
        public Put put(BlockSpot at, String block, int rotation) {
            if (unloaded.contains(at)) {
                return Put.WAIT;
            }
            if (claimed.contains(at)) {
                return Put.FORBIDDEN;
            }
            return blocks.merge(at, block, (old, next) -> old).equals(block) ? Put.DONE : Put.OCCUPIED;
        }
    };

    private final CampStore store = new CampStore() {
        @Override
        public List<Camp> load() {
            return List.of(saved);
        }

        @Override
        public boolean save(Camp camp) {
            if (!cannotSave) {
                saved = camp;
            }
            return !cannotSave;
        }

        @Override
        public boolean delete(UUID id) {
            return true;
        }
    };

    private final Builder builder = new Builder(store, ground, TribeRules::standard);

    private static Camp camp(int wood) {
        return Camp.founded(UUID.randomUUID(), "trork", "trork", CENTRE).stored(Map.of(WOOD, wood));
    }

    private static BlockSpot on(int plot, int x, int y, int z) {
        BlockSpot middle = Hut.middle(CENTRE, plot, 5);
        return new BlockSpot("default", middle.x() + x, middle.y() + y, middle.z() + z);
    }

    private Camp planned(Camp camp) {
        return builder.plan(camp, HUT, Set.of()).orElseThrow();
    }

    private Camp built(Camp camp) {
        return builder.work(camp, HUT, Set.of(), 16);
    }

    private static Camp stood(Camp camp) {
        return camp.housed(List.of(new Hut(0, 2, 2, 2)), 0, Duration.ZERO);
    }

    @Test
    void eachLayerIsPaidAndSavedBeforeItIsPlaced() {
        Camp camp = planned(camp(3));
        cannotSave = true;
        assertThat(built(camp)).isEqualTo(camp);
        assertThat(blocks).isEmpty();
        cannotSave = false;

        camp = built(camp);
        assertThat(camp.store()).containsEntry(WOOD, 1);
        assertThat(camp.huts()).containsExactly(new Hut(0, 2, 1, 1));
        assertThat(saved.huts()).containsExactly(new Hut(0, 2, 1, 0));
        assertThat(blocks).containsOnlyKeys(on(0, 0, 0, 0), on(0, 1, 0, 0));

        camp = built(camp);
        assertThat(camp.huts()).containsExactly(new Hut(0, 2, 2, 2));
        assertThat(camp.store()).doesNotContainKey(WOOD);
        assertThat(blocks).hasSize(3);
    }

    @Test
    void onlyAVillageBuildsNorthAndSouth() {
        Camp two = camp(3).housed(List.of(new Hut(0, 2, 2, 2), new Hut(1, 2, 2, 2)), 0, Duration.ZERO);
        assertThat(builder.plan(two, HUT, Set.of())).isEmpty();
        assertThat(planned(two.grown(two.growth().toVillage())).huts().getLast().plot())
                .isEqualTo(2);
        Camp camp = camp(3);
        blocks.put(on(0, 0, 0, 0), "Plant_Flower");
        blocks.put(on(1, 0, 0, 0), "Plant_Flower");
        assertThat(builder.plan(camp, HUT, Set.of())).isEmpty();
        assertThat(planned(camp.grown(camp.growth().toVillage()))
                        .huts()
                        .getFirst()
                        .plot())
                .isEqualTo(2);
    }

    @Test
    void withoutTheWoodForAWholeLayerNothingIsPlaced() {
        Camp camp = built(planned(camp(1)));

        assertThat(blocks).isEmpty();
        assertThat(camp.store()).containsEntry(WOOD, 1);
    }

    @Test
    void aLayerCutShortGoesOnWithoutPayingTwice() {
        Camp camp = builder.work(planned(camp(3)), HUT, Set.of(), 1);
        assertThat(blocks).hasSize(1);
        assertThat(camp.huts()).containsExactly(new Hut(0, 2, 1, 0, true));

        // Restarted from what was saved.
        camp = builder.work(saved, HUT, Set.of(), 1);

        assertThat(blocks).hasSize(2);
        assertThat(camp.huts()).containsExactly(new Hut(0, 2, 1, 1));
        assertThat(camp.store()).containsEntry(WOOD, 1);
    }

    @Test
    void onlyAirAndAWrittenDownPlantStillThereIsBuiltOn() {
        BlockSpot spot = on(0, 0, 0, 0);
        Camp camp = camp(3).settled(List.of(), List.of(new Plant(spot, GRASS)));

        blocks.put(spot, GRASS);
        assertThat(planned(camp).huts().getFirst().plot()).as("wild grass").isZero();

        blocks.put(spot, "Plant_Flower");
        assertThat(planned(camp).huts().getFirst().plot()).as("another plant").isEqualTo(1);

        blocks.put(spot, GRASS);
        assertThat(planned(camp.noted(spot)).huts().getFirst().plot())
                .as("placed")
                .isEqualTo(1);
        assertThat(planned(camp(3)).huts().getFirst().plot())
                .as("an admin's camp")
                .isEqualTo(1);
    }

    @Test
    void tilledSoilAClaimAndUnloadedLandAreNeverPlanned() {
        blocks.put(on(0, 0, -1, 0), "Soil_Dirt_Tilled");
        claimed.add(on(1, 0, 0, 0));
        // A claim shows when the camp asks to build.
        Camp camp = planned(camp(3));
        assertThat(camp.huts().getFirst().plot()).isEqualTo(1);
        camp = built(camp);
        assertThat(camp.huts()).isEmpty();
        assertThat(camp.store()).containsEntry(WOOD, 3);
        assertThat(camp.lost()).as("nothing was placed").isZero();

        blocks.clear();
        unloaded.add(on(0, 0, 0, 0));
        assertThat(builder.plan(camp(3), HUT, Set.of())).isEmpty();
    }

    @Test
    void aPlotWithSomethingBuiltOnItByTheTimeOfTheFirstLayerIsGivenUpUnpaid() {
        Camp camp = planned(camp(3));
        blocks.put(on(0, 0, 1, 0), "Wood_Oak_Planks");

        camp = built(camp);

        assertThat(camp.huts()).isEmpty();
        assertThat(camp.store()).containsEntry(WOOD, 3);
    }

    @Test
    void aClearedPlantIsNotedBeforeItGoesAndForgottenWhenTheHutStandsOnIt() {
        BlockSpot spot = on(0, 0, 0, 0);
        blocks.put(spot, GRASS);
        Camp camp = planned(camp(3).settled(List.of(), List.of(new Plant(spot, GRASS))));

        camp = builder.work(camp, HUT, Set.of(), 1);
        assertThat(saved.cleared()).containsExactly(new Plant(spot, GRASS));
        assertThat(blocks).doesNotContainKey(spot);

        camp = built(built(built(camp)));
        assertThat(camp.cleared()).isEmpty();
        assertThat(blocks.get(spot)).isEqualTo(WALL);
    }

    @Test
    void aStoppedCampPutsBackWhatItClearedAndMayClearItAgainLater() {
        BlockSpot spot = on(0, 0, 0, 0);
        blocks.put(spot, GRASS);
        Camp camp = planned(camp(3).settled(List.of(), List.of(new Plant(spot, GRASS))));
        camp = builder.work(camp, HUT, Set.of(), 1);

        camp = built(camp.in(Camp.State.STOPPED));

        assertThat(blocks).containsEntry(spot, GRASS).hasSize(1);
        assertThat(camp.cleared()).isEmpty();
        assertThat(camp.huts()).containsExactly(new Hut(0, 2, 1, 0));

        camp = built(built(camp.in(Camp.State.RUNNING)));
        assertThat(camp.huts()).containsExactly(new Hut(0, 2, 2, 2));
        assertThat(camp.store()).doesNotContainKey(WOOD);
    }

    @Test
    void aRemovedCampGivesBackWhatItClearedBeforeItIsGone() {
        BlockSpot spot = on(0, 0, 0, 0);
        blocks.put(spot, GRASS);
        Camp camp = planned(camp(3).settled(List.of(), List.of(new Plant(spot, GRASS))));
        camp = builder.work(camp, HUT, Set.of(), 1).in(Camp.State.REMOVING);
        unloaded.add(spot);

        camp = built(camp);
        assertThat(camp.gone()).isFalse();

        unloaded.clear();
        camp = built(camp);
        assertThat(camp.gone()).isTrue();
        assertThat(blocks).containsEntry(spot, GRASS);
    }

    @Test
    void aTreeOnThePlotIsPaidByTheHutAndItsSaplingGoesWhereNoBlockDoes() {
        BlockSpot under = on(0, 0, 0, 0);
        BlockSpot beside = on(0, 3, 0, 3);
        for (BlockSpot base : List.of(under, beside)) {
            blocks.put(base, WOOD);
            Camp camp = builder.plan(camp(3), HUT, Set.of(base)).orElseThrow();
            Lumber lumber = new Lumber(store, ground, TribeRules::standard);
            camp = lumber.fell(camp, base, SAPLING, List.of(Felling.Cell.of(base, WOOD)), true)
                    .orElseThrow();
            camp = lumber.work(camp, 16);
            assertThat(blocks).doesNotContainKey(base);
            assertThat(camp.cleared()).containsExactly(new Plant(base, SAPLING));

            camp = built(built(built(camp)));

            assertThat(camp.cleared()).isEmpty();
            assertThat(blocks).containsEntry(base, base.equals(under) ? WALL : SAPLING);
            blocks.clear();
        }
    }

    @Test
    void aStopBetweenFellingAndBuildingPlantsTheSapling() {
        BlockSpot base = on(0, 0, 0, 0);
        blocks.put(base, WOOD);
        Camp camp = builder.plan(camp(3), HUT, Set.of(base)).orElseThrow();
        Lumber lumber = new Lumber(store, ground, TribeRules::standard);
        camp = lumber.fell(camp, base, SAPLING, List.of(Felling.Cell.of(base, WOOD)), true)
                .orElseThrow();

        camp = lumber.work(camp.in(Camp.State.STOPPED), 16);

        assertThat(blocks).containsEntry(base, SAPLING);
        assertThat(camp.cleared()).isEmpty();
    }

    @Test
    void aPlotSaplingGrownDuringAStopIsFelledAgainAndTheHutFinished() {
        BlockSpot base = on(0, 0, 0, 0);
        BlockSpot above = on(0, 0, 1, 0);
        blocks.put(base, WOOD);
        Camp camp = builder.plan(camp(3), HUT, Set.of(base)).orElseThrow();
        Lumber lumber = new Lumber(store, ground, TribeRules::standard);
        camp = lumber.fell(camp, base, SAPLING, List.of(Felling.Cell.of(base, WOOD)), true)
                .orElseThrow();
        camp = lumber.work(camp.in(Camp.State.STOPPED), 16);
        blocks.put(base, WOOD);
        blocks.put(above, WOOD);
        camp = camp.in(Camp.State.RUNNING);

        assertThat(builder.work(camp, HUT, Set.of(base, above), 16)).isEqualTo(camp);
        camp = lumber.fell(
                        camp, base, SAPLING, List.of(Felling.Cell.of(above, WOOD), Felling.Cell.of(base, WOOD)), true)
                .orElseThrow();
        camp = built(built(lumber.work(camp, 16)));

        assertThat(camp.huts()).containsExactly(new Hut(0, 2, 2, 2));
        assertThat(blocks).containsEntry(base, WALL).containsEntry(above, WALL);
        assertThat(camp.cleared()).isEmpty();
    }

    @Test
    void theCampsWallsAreTheDesignsBlocksOnItsHutsThatNoPlayerPlaced() {
        Camp camp = stood(camp(0));
        Plant first = new Plant(on(0, 0, 0, 0), WALL);
        Plant second = new Plant(on(0, 1, 0, 0), WALL);

        assertThat(Builder.walls(camp, HUT))
                .contains(first, second)
                .hasSize(3)
                .doesNotContain(new Plant(on(1, 0, 0, 0), WALL), new Plant(on(0, 0, 0, 0), GRASS));
        assertThat(Builder.walls(camp.noted(first.at()), HUT)).hasSize(2).doesNotContain(first);
        for (int i = 0; i < Camp.MOST_PLACED; i++) {
            camp = camp.noted(new BlockSpot("default", i, 0, 0));
        }
        assertThat(Builder.walls(camp, HUT))
                .as("placements no longer all recorded")
                .isEmpty();
    }

    @Test
    void aTreeThatMustStayOnAPlotGivesThePlotUpAndTheOtherIsTaken() {
        Camp camp = planned(camp(3));
        blocks.put(on(0, 0, 0, 0), WOOD);

        camp = built(camp);

        assertThat(camp.huts()).isEmpty();
        assertThat(camp.store()).containsEntry(WOOD, 3);
        assertThat(planned(camp).huts()).containsExactly(new Hut(1, 2, 0, 0));
        assertThat(blocks).containsEntry(on(0, 0, 0, 0), WOOD);

        // The tree is gone: the plot is taken again, and built on.
        blocks.remove(on(0, 0, 0, 0));
        camp = built(planned(camp));
        assertThat(camp.huts()).containsExactly(new Hut(0, 2, 1, 1));
        assertThat(blocks).containsKey(on(0, 0, 0, 0));
    }

    @Test
    void aHutUnderHalfIsDroppedAndOnlyOneIsReplacedInSixHours() {
        Camp camp = stood(camp(9));
        blocks.put(on(0, 0, 0, 0), WALL);
        blocks.put(on(0, 1, 0, 0), WALL);
        assertThat(builder.check(camp, HUT).huts()).as("two of three").hasSize(1);
        blocks.remove(on(0, 1, 0, 0));
        unloaded.add(on(0, 0, 1, 0));
        assertThat(builder.check(camp, HUT).huts()).as("not all seen").hasSize(1);
        unloaded.clear();

        camp = builder.check(camp, HUT);
        assertThat(camp.huts()).isEmpty();
        assertThat(camp.lost()).isOne();
        blocks.clear();

        camp = planned(camp);
        assertThat(camp.lost()).isZero();
        assertThat(camp.rest()).isEqualTo(Duration.ofHours(6));
        camp = built(built(camp));
        blocks.clear();
        camp = builder.check(camp, HUT);
        assertThat(builder.plan(camp, HUT, Set.of())).as("too soon").isEmpty();

        assertThat(builder.plan(camp.aged(Duration.ofHours(6)), HUT, Set.of())).isPresent();
    }

    @Test
    void aTreeNotYetFelledOnThePlotIsWaitedFor() {
        BlockSpot base = on(0, 0, 0, 0);
        blocks.put(base, WOOD);
        Camp camp = builder.plan(camp(3), HUT, Set.of(base)).orElseThrow();

        assertThat(builder.work(camp, HUT, Set.of(base), 16)).isEqualTo(camp);
        camp = new Lumber(store, ground, TribeRules::standard)
                .fell(camp, base, SAPLING, List.of(Felling.Cell.of(base, WOOD)), true)
                .orElseThrow();
        assertThat(builder.work(camp, HUT, Set.of(), 16)).as("an open felling").isEqualTo(camp);
        assertThat(blocks).containsOnlyKeys(base);
    }

    // One layer of three walls.
    private static final List<Piece> ROW =
            List.of(new Piece(0, 0, 0, WALL, 0), new Piece(1, 0, 0, WALL, 0), new Piece(2, 0, 0, WALL, 0));

    @Test
    void aLayerGivenUpHalfWayRefundsOnlyWhatIsNotStanding() {
        Camp camp = builder.plan(camp(3), ROW, Set.of()).orElseThrow();
        camp = builder.work(camp, ROW, Set.of(), 2);
        blocks.put(on(0, 2, 0, 0), "Wood_Oak_Planks");

        camp = builder.work(camp, ROW, Set.of(), 16);

        assertThat(camp.huts()).isEmpty();
        assertThat(camp.store()).containsEntry(WOOD, 1);
    }

    @Test
    void aSpotThatCannotBeReadIsNotRefunded() {
        Camp camp = builder.plan(camp(3), ROW, Set.of()).orElseThrow();
        camp = builder.work(camp, ROW, Set.of(), 1);
        blocks.put(on(0, 1, 0, 0), "Wood_Oak_Planks");
        unloaded.add(on(0, 2, 0, 0));

        camp = builder.work(camp, ROW, Set.of(), 16);

        assertThat(camp.huts()).isEmpty();
        assertThat(camp.store()).containsEntry(WOOD, 1);
    }

    @Test
    void aHutGivenUpAfterItsFirstBlockIsLostAndReplacedByTheSameRule() {
        Camp camp = built(planned(camp(9)));
        blocks.put(on(0, 0, 1, 0), "Wood_Oak_Planks");
        camp = built(camp);
        assertThat(camp.huts()).isEmpty();
        assertThat(camp.lost()).isOne();
        blocks.clear();

        camp = planned(camp);
        assertThat(camp.rest()).isEqualTo(Duration.ofHours(6));
        camp = built(camp);
        blocks.put(on(0, 0, 1, 0), "Wood_Oak_Planks");
        camp = built(camp);
        blocks.clear();

        assertThat(builder.plan(camp, HUT, Set.of())).as("too soon").isEmpty();
        assertThat(builder.plan(camp.aged(Duration.ofHours(6)), HUT, Set.of())).isPresent();
    }

    @Test
    void aBlockPlacedAndBrokenAgainStillMakesTheHutLost() {
        Camp camp = builder.work(planned(camp(3)), HUT, Set.of(), 1);
        // Broken, and something else put where it stood.
        blocks.put(on(0, 0, 0, 0), "Wood_Oak_Planks");

        camp = built(camp);

        assertThat(camp.huts()).isEmpty();
        assertThat(camp.lost()).isOne();
    }

    @Test
    void oneHutAtATimeAndNoMoreThanTwo() {
        Camp camp = planned(camp(9));
        assertThat(builder.plan(camp, HUT, Set.of())).isEmpty();

        camp = planned(built(built(camp)));
        assertThat(camp.huts()).extracting(Hut::plot).containsExactly(0, 1);
        camp = built(built(camp));
        assertThat(builder.plan(camp, HUT, Set.of())).isEmpty();
    }

    @Test
    void aModsNoPaysAndPlacesNothingAndTheHutWaits() {
        List<Integer> asked = new java.util.ArrayList<>();
        Builder refused = new Builder(store, ground, TribeRules::standard, new CampRule() {
            @Override
            public boolean mayBuild(Camp camp, int layer) {
                asked.add(layer);
                return false;
            }
        });
        Camp camp = planned(camp(3));

        Camp after = refused.work(camp, HUT, Set.of(), 16);

        assertThat(asked).containsExactly(1);
        assertThat(after).isEqualTo(camp);
        assertThat(blocks).isEmpty();
    }

    // Three blocks wide: it takes the old hut's two walls in and needs one more.
    private static final List<Piece> BIG = List.of(
            new Piece(-1, 0, 0, "Big_Wall", 0), new Piece(1, 0, 0, "Big_Wall", 0), new Piece(0, 1, 0, "Big_Wall", 0));

    private static final Function<Hut, Optional<List<Piece>>> DESIGNS =
            hut -> Optional.of(hut.prefab().equals("Big") ? BIG : HUT);

    private Optional<Camp> upgraded(Camp camp) {
        return builder.upgrade(camp, "Big", BIG, hut -> hut.prefab().isEmpty(), DESIGNS);
    }

    // Both camp huts stand, block by block.
    private Camp twoStanding(int wood) {
        for (int plot = 0; plot < 2; plot++) {
            for (Piece piece : HUT) {
                blocks.put(on(plot, piece.x(), piece.y(), piece.z()), WALL);
            }
        }
        saved = camp(wood).housed(List.of(new Hut(0, 2, 2, 2), new Hut(1, 2, 2, 2)), 0, Duration.ZERO);
        return saved;
    }

    // Plot 0 is the same spot for both designs: neither reaches further than the tent.
    @Test
    void anUpgradeIsSavedBeforeAnythingIsBrokenAndOnlyOneInSixHours() {
        Camp camp = upgraded(twoStanding(10)).orElseThrow();

        assertThat(camp.huts()).first().isEqualTo(new Hut(0, 2, 0, 0, false, "Big", ""));
        assertThat(saved).isEqualTo(camp);
        assertThat(camp.rest()).isEqualTo(Duration.ofHours(6));
        assertThat(blocks).containsEntry(on(0, 0, 0, 0), WALL);
    }

    @Test
    void noUpgradeWhileAHutIsMissingOrBeingBuiltOrTheWaitRuns() {
        Camp two = twoStanding(10);

        assertThat(upgraded(two.housed(two.huts().subList(0, 1), 0, Duration.ZERO)))
                .isEmpty();
        assertThat(upgraded(two.housed(List.of(new Hut(0, 2, 2, 2), new Hut(1, 2, 1, 1)), 0, Duration.ZERO)))
                .isEmpty();
        assertThat(upgraded(two.housed(two.huts(), 0, Duration.ofHours(1)))).isEmpty();
        assertThat(upgraded(two)).isPresent();
    }

    @Test
    void anUpgradeKeepsOffAPlayersBlockAClaimAndAnotherHutsPlot() {
        Camp two = twoStanding(10);

        // A block of somebody's where the new wall would go on both plots.
        blocks.put(on(0, -1, 0, 0), "Chest");
        blocks.put(on(1, -1, 0, 0), "Chest");
        assertThat(upgraded(two)).isEmpty();

        blocks.remove(on(0, -1, 0, 0));
        claimed.add(on(0, -1, 0, 0));
        assertThat(upgraded(two)).isEmpty();

        claimed.clear();
        List<Piece> wide = List.of(new Piece(-10, 0, 0, "Big_Wall", 0), new Piece(10, 0, 0, "Big_Wall", 0));
        Camp north =
                two.housed(List.of(new Hut(0, 2, 2, 2), new Hut(1, 2, 2, 2), new Hut(2, 2, 2, 2)), 0, Duration.ZERO);
        assertThat(builder.upgrade(north, "Big", wide, hut -> hut.plot() == 0, DESIGNS))
                .isEmpty();
    }

    @Test
    void theOldBlocksInTheWayGoBackToTheStoreAndTheRestStand() {
        Camp camp = upgraded(twoStanding(3)).orElseThrow();
        BlockSpot added = on(0, 0, 0, 3);
        blocks.put(added, WALL);

        for (int i = 0; i < 4; i++) {
            camp = builder.work(camp, BIG, HUT, Set.of(), 16);
        }

        assertThat(camp.huts()).first().isEqualTo(new Hut(0, 2, 2, 2, true, "Big"));
        // The old wall in the middle is gone, the new ones stand, and what somebody added stays.
        assertThat(blocks).doesNotContainKey(on(0, 0, 0, 0)).containsEntry(on(0, -1, 0, 0), "Big_Wall");
        assertThat(blocks).containsEntry(on(0, 1, 0, 0), "Big_Wall").containsEntry(added, WALL);
        // Three paid for the layers, three came back from the old hut.
        assertThat(camp.store()).containsEntry(WOOD, 3);
    }

    @Test
    void anUpgradeRefusedBeforeAnythingIsBrokenKeepsTheOldHut() {
        Camp camp = upgraded(twoStanding(10)).orElseThrow();
        // Claimed after it was planned: the first old block to break is refused.
        claimed.add(on(0, 0, 0, 0));
        claimed.add(on(0, 1, 0, 0));
        claimed.add(on(0, 0, 1, 0));

        camp = builder.work(camp, BIG, HUT, Set.of(), 16);

        assertThat(camp.huts()).first().isEqualTo(new Hut(0, 2, 2, 2, true, ""));
        assertThat(camp.lost()).isZero();
    }

    @Test
    void theOldDesignsBlocksStayTheCampsWallsWhileItRebuilds() {
        Camp camp = upgraded(twoStanding(10)).orElseThrow();

        assertThat(Builder.walls(camp, DESIGNS))
                .contains(new Plant(on(0, 0, 0, 0), WALL), new Plant(on(0, -1, 0, 0), "Big_Wall"));
    }

    @Test
    void aBlockAPlayerPlacedIsNotTakenDownWithTheOldHut() {
        Camp camp = upgraded(twoStanding(3)).orElseThrow().noted(on(0, 0, 0, 0));

        camp = builder.work(camp, BIG, HUT, Set.of(), 16);

        assertThat(blocks).containsEntry(on(0, 0, 0, 0), WALL);
        assertThat(camp.huts()).first().matches(Hut::begun);
    }

    @Test
    void aBlockBothDesignsHaveAtTheSameSpotStaysStanding() {
        List<Piece> shared = List.of(
                new Piece(-1, 0, 0, "Big_Wall", 0), new Piece(1, 0, 0, WALL, 0), new Piece(0, 1, 0, "Big_Wall", 0));
        Camp camp = upgraded(twoStanding(0)).orElseThrow();

        camp = builder.work(camp, shared, HUT, Set.of(), 16);

        // Two old blocks came down, not the shared one: their two trunks pay the new layer exactly.
        assertThat(blocks).containsEntry(on(0, 1, 0, 0), WALL);
        assertThat(camp.huts().getFirst().paid()).isEqualTo(1);
        assertThat(camp.store().getOrDefault(WOOD, 0)).isZero();
    }

    // Approved for now: a hut's middle moves with its reach, and what the new plot does not cover stays standing.
    @Test
    void aWiderNorthHutLeavesTheOldBlocksOutsideItsPlot() {
        List<Piece> old =
                List.of(new Piece(0, 0, 0, WALL, 0), new Piece(0, 0, 5, WALL, 0), new Piece(0, 1, 0, WALL, 0));
        BlockSpot inside = Hut.spots(CENTRE, 2, old).get(0);
        BlockSpot outside = Hut.spots(CENTRE, 2, old).get(1);

        Camp camp = rebuilding(2, old, WIDE);

        assertThat(blocks).doesNotContainKey(inside).containsEntry(outside, WALL);
        assertThat(camp.huts()).first().matches(Hut::finished);
    }

    @Test
    void aNarrowerHutLeavesTheOuterPartOfTheOldOne() {
        List<Piece> old =
                List.of(new Piece(0, 0, 0, WALL, 0), new Piece(7, 0, 0, WALL, 0), new Piece(0, 1, 0, WALL, 0));
        BlockSpot inside = Hut.spots(CENTRE, 0, old).get(0);
        BlockSpot outside = Hut.spots(CENTRE, 0, old).get(1);

        Camp camp = rebuilding(0, old, BIG);

        assertThat(blocks).doesNotContainKey(inside).containsEntry(outside, WALL);
        assertThat(camp.huts()).first().matches(Hut::finished);
    }

    private static final List<Piece> WIDE = List.of(
            new Piece(-7, 0, 0, "Big_Wall", 0), new Piece(7, 0, 0, "Big_Wall", 0), new Piece(0, 1, 0, "Big_Wall", 0));

    private Camp rebuilding(int plot, List<Piece> old, List<Piece> design) {
        List<BlockSpot> spots = Hut.spots(CENTRE, plot, old);
        for (int i = 0; i < old.size(); i++) {
            blocks.put(spots.get(i), old.get(i).block());
        }
        saved = camp(10).housed(List.of(new Hut(plot, 2, 0, 0, false, "Big", "")), 0, Duration.ZERO);
        Camp camp = saved;
        for (int i = 0; i < 4; i++) {
            camp = builder.work(camp, design, old, Set.of(), 16);
        }
        return camp;
    }
}
