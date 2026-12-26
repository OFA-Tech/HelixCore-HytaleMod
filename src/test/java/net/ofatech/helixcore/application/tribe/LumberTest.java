package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.TribeGround;
import org.junit.jupiter.api.Test;

class LumberTest {

    private static final BlockSpot BASE = spot(0);
    private static final String TRUNK = "Wood_Oak_Trunk";
    private static final String SAPLING = "Plant_Sapling_Oak";

    private static final class World implements TribeGround {

        private final Map<BlockSpot, String> blocks = new HashMap<>();
        private final List<BlockSpot> cuts = new ArrayList<>();
        private BlockSpot forbidden;
        private boolean unreadable;

        @Override
        public Cut cut(BlockSpot at, String block) {
            if (unreadable) {
                return new Cut.Wait();
            }
            if (at.equals(forbidden)) {
                return new Cut.Forbidden();
            }
            if (!blocks.remove(at, block)) {
                return new Cut.Gone();
            }
            cuts.add(at);
            return new Cut.Taken(Map.of("wood", 1));
        }

        @Override
        public Optional<String> block(BlockSpot at) {
            return unreadable ? Optional.empty() : Optional.of(blocks.getOrDefault(at, "Empty"));
        }

        @Override
        public Put put(BlockSpot at, String block, int rotation) {
            if (unreadable) {
                return Put.WAIT;
            }
            return block.equals(blocks.merge(at, block, (old, next) -> old)) ? Put.DONE : Put.OCCUPIED;
        }
    }

    private static final class Saved implements CampStore {

        private Camp last;
        private boolean full;

        @Override
        public List<Camp> load() {
            return List.of(last);
        }

        @Override
        public boolean save(Camp camp) {
            if (!full) {
                last = camp;
            }
            return !full;
        }

        @Override
        public boolean delete(UUID id) {
            return true;
        }
    }

    private final Saved saved = new Saved();
    private final World world = new World();
    private final Lumber lumber = new Lumber(saved, world, TribeRules::standard);

    private static BlockSpot spot(int up) {
        return new BlockSpot("default", 0, 64 + up, 0);
    }

    private static Camp camp() {
        return Camp.founded(UUID.randomUUID(), "trork", "trork", spot(0));
    }

    // Top down, as the tree rules hand it over.
    private static List<Felling.Cell> tree() {
        return List.of(
                Felling.Cell.of(spot(2), TRUNK), Felling.Cell.of(spot(1), TRUNK), Felling.Cell.of(spot(0), TRUNK));
    }

    private void grow() {
        tree().forEach(cell -> world.blocks.put(cell.at(), cell.block()));
    }

    private Camp started() {
        grow();
        return lumber.fell(camp(), BASE, SAPLING, tree(), false).orElseThrow();
    }

    private Camp finish(Camp camp) {
        for (int pass = 0; pass < 9; pass++) {
            camp = lumber.work(camp, 2);
        }
        return camp;
    }

    @Test
    void theDebtIsSavedBeforeTheFirstCut() {
        Camp camp = started();

        assertThat(world.cuts).isEmpty();
        assertThat(saved.last).isEqualTo(camp);
        assertThat(camp.debts()).hasSize(1);
    }

    @Test
    void nothingIsCutIfTheDebtCannotBeSaved() {
        grow();
        saved.full = true;

        assertThat(lumber.fell(camp(), BASE, SAPLING, tree(), false)).isEmpty();
    }

    @Test
    void aTreeIsCutInTheGivenOrderItsWoodStoredAndItsSaplingPlanted() {
        Camp camp = finish(started());

        assertThat(world.cuts).containsExactly(spot(2), spot(1), spot(0));
        assertThat(world.blocks).containsExactly(Map.entry(BASE, SAPLING));
        assertThat(camp.store()).containsExactly(Map.entry("wood", 3));
        assertThat(camp.debts()).isEmpty();
        assertThat(camp.recent()).hasSize(1);
    }

    @Test
    void onePassCutsNoMoreThanItMay() {
        lumber.work(started(), 2);

        assertThat(world.cuts).hasSize(2);
    }

    @Test
    void aStoppedCampFinishesItsTreeAndStartsNoOther() {
        Camp camp = finish(lumber.work(started(), 1).in(Camp.State.STOPPED));

        assertThat(world.blocks).containsExactly(Map.entry(BASE, SAPLING));
        grow();
        assertThat(lumber.fell(camp, BASE, SAPLING, tree(), false)).isEmpty();
    }

    @Test
    void aRemovedCampIsFinishedOnlyWhenNothingIsOwed() {
        Camp camp = lumber.work(started(), 1).in(Camp.State.REMOVING);

        assertThat(camp.gone()).isFalse();
        camp = finish(camp);

        assertThat(camp.gone()).as("the closed tree is still looked at").isFalse();
        assertThat(camp.aged(Duration.ofHours(1)).gone()).isTrue();
    }

    @Test
    void oneTreeAtATimeAndNoneWithAFullStore() {
        Camp camp = started();
        assertThat(lumber.fell(camp, BASE, SAPLING, tree(), false)).isEmpty();

        Camp full = camp().stored(Map.of("Wood_Oak_Trunk", Camp.STORE_EACH));
        assertThat(lumber.fell(full, BASE, SAPLING, tree(), false)).isEmpty();
    }

    @Test
    void aClaimMadeInTheMiddleLeavesTheTreeAsItIs() {
        Camp camp = started();
        world.forbidden = spot(1);

        camp = finish(camp);

        assertThat(world.blocks).containsOnlyKeys(spot(1), spot(0));
        assertThat(camp.debts()).isEmpty();
        // Later the claim is gone and so is the rest of the tree: still nothing goes back.
        world.forbidden = null;
        world.blocks.clear();
        assertThat(finish(camp.restarted()).debts()).isEmpty();
        assertThat(world.blocks).doesNotContainValue(SAPLING);
    }

    @Test
    void whatCannotBeReadWaits() {
        Camp camp = lumber.work(started(), 1).restarted();
        world.unreadable = true;

        assertThat(finish(camp)).isEqualTo(camp);
    }

    @Test
    void aSpotSomeoneTookGetsNoSapling() {
        Camp camp = lumber.work(started(), 3);
        world.blocks.put(BASE, "Rock_Stone");

        camp = finish(camp);

        assertThat(world.blocks).containsExactly(Map.entry(BASE, "Rock_Stone"));
        assertThat(camp.debts()).isEmpty();
    }

    // The camp file and the world may each have got further than the other when the server dies.
    @Test
    void aCrashAnywhereLeavesNoHoleAndNeverGivesWoodTwice() {
        for (int inFile = 0; inFile <= 4; inFile++) {
            for (int inWorld = 0; inWorld <= 4; inWorld++) {
                String crash = "file " + inFile + ", world " + inWorld;
                world.blocks.clear();
                Camp camp = started();
                Camp file = camp;
                Map<BlockSpot, String> land = new HashMap<>(world.blocks);
                for (int step = 1; step <= 4; step++) {
                    // Three cuts, then the sapling.
                    camp = lumber.work(camp, step < 4 ? 1 : 0);
                    if (step == inFile) {
                        file = camp;
                    }
                    if (step == inWorld) {
                        land = new HashMap<>(world.blocks);
                    }
                }
                world.blocks.clear();
                world.blocks.putAll(land);

                Camp after = finish(file.restarted());

                assertThat(world.blocks).as(crash).containsExactly(Map.entry(BASE, SAPLING));
                assertThat(after.store().getOrDefault("wood", 0))
                        .as(crash)
                        .isEqualTo(3 - Math.max(0, Math.min(inWorld, 3) - Math.min(inFile, 3)));
            }
        }
    }

    @Test
    void aFellingIsForgottenAfterFiveMinutesOfRunning() {
        Camp camp = finish(started());

        assertThat(camp.aged(Duration.ofMinutes(4)).recent()).hasSize(1);
        assertThat(camp.aged(Duration.ofMinutes(4)).aged(Duration.ofMinutes(2)).recent())
                .isEmpty();
    }

    @Test
    void aModsNoLeavesTheTreeStandingWithNoDebt() {
        grow();
        Lumber refused = new Lumber(saved, world, TribeRules::standard, new CampRule() {
            @Override
            public boolean mayFell(Camp camp, BlockSpot base) {
                return !base.equals(BASE);
            }
        });

        assertThat(refused.fell(camp(), BASE, SAPLING, tree(), false)).isEmpty();
        assertThat(saved.last).isNull();
    }

    // The hut paid for the tree: once it stands, a restart must not plant in it.
    @Test
    void aRestartPlantsNoSaplingWhereAHutPaidForTheTree() {
        grow();
        Camp camp = finish(lumber.fell(camp(), BASE, SAPLING, tree(), true).orElseThrow());
        world.blocks.clear();

        finish(camp.restarted());

        assertThat(world.blocks).isEmpty();
    }
}
