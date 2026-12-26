package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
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
    private boolean unreadableClaims;
    private boolean claimedTrees;
    private int reads;

    private final Surveyor surveyor = new Surveyor(
            this::block,
            (world, x, z) -> OptionalInt.of(top(x, z)),
            TreeKind.standard(),
            spot -> !claimedTrees,
            () -> unreadableClaims,
            () -> 12,
            () -> 2);

    private static BlockSpot at(int x, int y, int z) {
        return new BlockSpot(WORLD, x, y, z);
    }

    private TreeScan.Block block(BlockSpot spot) {
        reads++;
        if (spot.equals(unloaded)) {
            return null;
        }
        String id = blocks.getOrDefault(spot, spot.y() <= ground ? "Soil_Grass" : "Empty");
        return new TreeScan.Block(id, false);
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
            surveyor.tick();
            int before = reads;
            Optional<TribeLand.Survey> survey = surveyor.survey(WORLD, 0, 0);
            // A column already begun is finished, and a tree already begun takes what is left.
            assertThat(reads - before).isLessThanOrEqualTo(Surveyor.READS + Surveyor.DEEPEST);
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
        surveyor.tick();
        assertThat(surveyor.survey(WORLD, 0, 0)).isEmpty();

        assertThat(survey()).isEqualTo(new TribeLand.Survey(70, true, true, false, 2));
    }

    @Test
    void oneTickIsSharedByAllCells() {
        surveyor.tick();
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
    void anUnreadableBlockOrUnreadableClaimsGiveNoAnswer() {
        oak(0, -8);
        oak(0, 8);
        unloaded = at(0, 70, -8);
        for (int tick = 0; tick < 100; tick++) {
            surveyor.tick();
            assertThat(surveyor.survey(WORLD, 0, 0)).isEmpty();
        }

        unloaded = null;
        unreadableClaims = true;
        surveyor.tick();
        assertThat(surveyor.survey(WORLD, 0, 0)).isEmpty();

        unreadableClaims = false;
        assertThat(survey().trees()).isEqualTo(2);
    }

    @Test
    void theWildPlantsOfBothPlotsAreListedAndNothingElse() {
        blocks.put(at(3, 70, 0), "Plant_Grass_Lush");
        blocks.put(at(-11, 70, 4), "Plant_Flower_Common_Red");
        blocks.put(at(7, 70, 0), "Plant_Sapling_Oak");
        blocks.put(at(2, 70, 0), "Plant_Grass_Lush");
        surveyor.tick();

        assertThat(surveyor.plants(WORLD, 0, 0))
                .hasValueSatisfying(plants -> assertThat(plants)
                        .containsExactlyInAnyOrder(
                                new Plant(at(3, 70, 0), "Plant_Grass_Lush"),
                                new Plant(at(-11, 70, 4), "Plant_Flower_Common_Red")));
    }

    @Test
    void plantsWaitForTheWholeOfBothPlots() {
        unloaded = at(-7, 70, 0);
        surveyor.tick();
        assertThat(surveyor.plants(WORLD, 0, 0)).isEmpty();

        unloaded = null;
        surveyor.tick();
        assertThat(surveyor.plants(WORLD, 0, 0)).contains(List.of());
    }
}
