package net.ofatech.helixcore.domain.model.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import org.junit.jupiter.api.Test;

class TreeScanTest {

    private final Map<BlockSpot, TreeScan.Block> world = new HashMap<>();
    private final Set<BlockSpot> claimed = new HashSet<>();
    private final Set<BlockSpot> placed = new HashSet<>();
    private final Set<BlockSpot> unloaded = new HashSet<>();
    private int reads;
    private final Set<Plant> built = new HashSet<>();
    private final Set<Plant> planted = new HashSet<>();

    private static BlockSpot at(int x, int y, int z) {
        return new BlockSpot("default", x, y, z);
    }

    private void put(int x, int y, int z, String id) {
        world.put(at(x, y, z), new TreeScan.Block(id, false));
    }

    // Soil, a trunk of four, a 3 x 3 of leaves around the top and one above it: nine leaves.
    private void tree(int x, String kind, String leaves) {
        put(x, 0, 0, "Soil_Grass");
        for (int y = 1; y <= 4; y++) {
            put(x, y, 0, "Wood_" + kind + "_Trunk");
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    put(x + dx, 4, dz, leaves);
                }
            }
        }
        put(x, 5, 0, leaves);
    }

    private void oak() {
        tree(0, "Oak", "Plant_Leaves_Oak");
    }

    private TreeScan scan() {
        return new TreeScan(
                TreeKind.standard(),
                spot -> {
                    reads++;
                    return unloaded.contains(spot)
                            ? null
                            : world.getOrDefault(spot, new TreeScan.Block("Empty", false));
                },
                spot -> !claimed.contains(spot),
                placed::contains,
                built::contains,
                planted::contains,
                at(0, 2, 0));
    }

    private TreeScan.Result result() {
        return scan().step(100_000).orElseThrow();
    }

    private void rejected(String why) {
        assertThat(result().tree()).as(why).isNull();
    }

    @Test
    void anOakIsTakenLeavesFirstThenFromTheTopDownForItsOwnSapling() {
        oak();

        TreeScan.Tree tree = result().tree();

        assertThat(tree.base()).isEqualTo(at(0, 1, 0));
        assertThat(tree.sapling()).isEqualTo("Plant_Sapling_Oak");
        assertThat(tree.cells()).hasSize(13);
        assertThat(tree.cells().subList(0, 9)).allMatch(c -> c.block().equals("Plant_Leaves_Oak"));
        assertThat(tree.cells().subList(9, 13)).extracting(c -> c.at().y()).containsExactly(4, 3, 2, 1);
    }

    @Test
    void theLeavesSayWhichSaplingAFirGrewFrom() {
        tree(0, "Fir", "Plant_Leaves_Fir_Snow");

        assertThat(result().tree().sapling()).isEqualTo("Plant_Sapling_Spruce_Frozen");
    }

    @Test
    void fewerThanEightLeavesOfItsKindIsNoTree() {
        oak();
        world.remove(at(0, 5, 0));
        assertThat(result().tree()).isNotNull();
        world.remove(at(1, 4, 0));
        rejected("seven leaves");
        put(1, 4, 0, "Plant_Leaves_Birch");
        rejected("another kind's leaf");
    }

    @Test
    void woodWithoutASaplingIsNeverCut() {
        tree(0, "Blackwood", "Plant_Leaves_Oak");

        rejected("no sapling");
    }

    @Test
    void itMustStandOnSoil() {
        oak();
        put(0, 0, 0, "Rock_Stone");

        rejected("on rock");
    }

    @Test
    void aTrunkAPlayerPlacedIsNeverCut() {
        oak();
        world.put(at(0, 3, 0), new TreeScan.Block("Wood_Oak_Trunk", true));
        rejected("marked by the game");

        oak();
        placed.add(at(0, 3, 0));
        rejected("seen placed");
    }

    @Test
    void aTreeAtTheWatersEdgeIsStillATree() {
        oak();
        put(1, 1, 0, "Fluid");

        assertThat(result().tree()).isNotNull();
    }

    @Test
    void aTreeWithAHandPlacedLeafIsLeftAlone() {
        oak();
        world.put(at(1, 4, 0), new TreeScan.Block("Plant_Leaves_Oak", true));
        put(0, 6, 0, "Plant_Leaves_Oak");
        rejected("marked by the game");

        oak();
        placed.add(at(1, 4, 0));
        rejected("seen placed");
    }

    @Test
    void aSaplingAPlayerPlantedStaysTheirs() {
        oak();
        placed.add(at(0, 1, 0));

        rejected("grown from a player's sapling");
    }

    @Test
    void somethingBuiltAgainstItsWoodMakesItNoTree() {
        for (String built : List.of("Wood_Oak_Planks", "Cloth_Red", "Furniture_Crude_Torch", "Wood_Birch_Trunk")) {
            world.clear();
            oak();
            put(1, 2, 0, built);

            rejected(built);
        }
    }

    @Test
    void airPlantsFruitAndGroundMayTouchItsWood() {
        oak();
        put(1, 2, 0, "Plant_Vine_Hanging");
        put(-1, 2, 0, "Plant_Fruit_Apple");
        put(0, 2, 1, "Soil_Dirt");

        assertThat(result().tree()).isNotNull();
    }

    private void wall(int x, int y, int z, String id) {
        put(x, y, z, id);
        built.add(new Plant(at(x, y, z), id));
    }

    @Test
    void theCampsOwnTreeMayLeanOnTheCampsOwnWall() {
        oak();
        wall(1, 2, 0, "Cloth_Trork");
        rejected("an ordinary tree beside the same wall");
        planted.add(new Plant(at(0, 1, 0), "Plant_Sapling_Birch"));
        rejected("another sapling was planted there");
        planted.add(new Plant(at(0, 1, 0), "Plant_Sapling_Oak"));

        assertThat(result().tree().cells())
                .hasSize(13)
                .extracting(Felling.Cell::at)
                .doesNotContain(at(1, 2, 0));
        put(-1, 2, 0, "Cloth_Trork");
        rejected("a block the camp did not build");
    }

    @Test
    void aWallOfWoodIsNeverCut() {
        oak();
        planted.add(new Plant(at(0, 1, 0), "Plant_Sapling_Oak"));
        wall(1, 2, 0, "Wood_Oak_Trunk");

        assertThat(result().tree().cells())
                .hasSize(13)
                .extracting(Felling.Cell::at)
                .doesNotContain(at(1, 2, 0));
        wall(1, 4, 0, "Plant_Leaves_Oak");
        assertThat(result().tree().cells()).extracting(Felling.Cell::at).doesNotContain(at(1, 2, 0), at(1, 4, 0));
    }

    @Test
    void twoTrunksStandingApartAreNotOneTree() {
        oak();
        for (int x = 1; x <= 3; x++) {
            put(x, 4, 0, "Wood_Oak_Trunk");
        }
        put(3, 0, 0, "Soil_Grass");
        for (int y = 1; y <= 3; y++) {
            put(3, y, 0, "Wood_Oak_Trunk");
        }

        rejected("joined at the top");
    }

    @Test
    void leavesOfTheNeighbourStay() {
        oak();
        tree(4, "Oak", "Plant_Leaves_Oak");
        put(2, 4, 0, "Plant_Leaves_Oak");

        assertThat(result().tree().cells())
                .extracting(Felling.Cell::at)
                .doesNotContain(at(3, 4, 0), at(4, 5, 0), at(4, 4, 0));
    }

    @Test
    void nothingInOrNextToAClaimOrAHomeIsCut() {
        oak();
        claimed.add(at(1, 4, 1));

        rejected("one leaf is claimed");
    }

    @Test
    void moreThanTwoThousandBlocksIsNoTree() {
        oak();
        for (int y = 5; y <= 2010; y++) {
            put(0, y, 0, "Wood_Oak_Trunk");
        }

        rejected("too big");
    }

    @Test
    void theScanReadsNoMoreThanAllowedPerStepAndEachBlockOnce() {
        oak();
        TreeScan scan = scan();
        int steps = 0;
        var found = scan.step(50);
        assertThat(found).isEmpty();
        while (found.isEmpty()) {
            assertThat(reads).isLessThanOrEqualTo(50 * ++steps);
            found = scan.step(50);
        }
        int total = reads;
        reads = 0;
        result();

        assertThat(found.orElseThrow().tree()).isNotNull();
        assertThat(total).isEqualTo(reads);
    }

    @Test
    void aStepDoesOnlyNewWorkHoweverBigTheTree() {
        oak();
        for (int y = 5; y <= 1500; y++) {
            put(0, y, 0, "Wood_Oak_Trunk");
        }
        put(0, 1501, 0, "Plant_Leaves_Oak");
        for (int y = 1493; y <= 1500; y++) {
            put(1, y, 0, "Plant_Leaves_Oak");
        }
        TreeScan whole = scan();
        var atOnce = whole.step(1_000_000).orElseThrow().tree();
        assertThat(atOnce).isNotNull();

        TreeScan scan = scan();
        long done = 0;
        var found = scan.step(100);
        while (true) {
            // One block's look may run past the allowance, never more.
            assertThat(scan.looked()).isLessThanOrEqualTo(100 * TreeScan.LOOKS_PER_READ + 50);
            done += scan.looked();
            if (found.isPresent()) {
                break;
            }
            found = scan.step(100);
        }

        assertThat(found.get().tree()).isEqualTo(atOnce);
        assertThat(done).isLessThan(whole.looked() * 2L);
    }

    @Test
    void unloadedLandGivesNoAnswer() {
        oak();
        unloaded.add(at(1, 4, 0));

        assertThat(result()).isEqualTo(TreeScan.Result.UNKNOWN);
    }
}
