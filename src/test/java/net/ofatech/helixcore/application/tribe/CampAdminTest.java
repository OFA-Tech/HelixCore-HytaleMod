package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Piece;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.TribeGround;
import org.junit.jupiter.api.Test;

/** Stopping, removing and the limits, on a world of single blocks. */
class CampAdminTest {

    private static final String WOOD = "Wood_Oak_Trunk";
    private static final String WALL = "Cloth_Trork";
    private static final String SAPLING = "Plant_Sapling_Oak";
    private static final String GRASS = "Plant_Grass";
    private static final BlockSpot CENTRE = new BlockSpot("default", 0, 64, 0);
    private static final BlockSpot BASE = new BlockSpot("default", 30, 64, 0);
    private static final List<Piece> HUT =
            List.of(new Piece(0, 0, 0, WALL, 0), new Piece(1, 0, 0, WALL, 0), new Piece(0, 1, 0, WALL, 0));

    private TribeRules rules = TribeRules.standard();
    private final Map<BlockSpot, String> blocks = new HashMap<>();
    private final Map<UUID, Camp> files = new LinkedHashMap<>();
    private final Set<UUID> deletedMembers = new HashSet<>();
    private boolean claimsUnreadable;
    private boolean unloaded;
    private boolean cannotSave;
    private boolean cannotDeleteMembers;

    private final TribeGround ground = new TribeGround() {
        @Override
        public boolean claimsUnreadable() {
            return claimsUnreadable;
        }

        @Override
        public Cut cut(BlockSpot at, String block) {
            if (unloaded) {
                return new Cut.Wait();
            }
            return blocks.remove(at, block) ? new Cut.Taken(Map.of(block, 1)) : new Cut.Gone();
        }

        @Override
        public Optional<String> block(BlockSpot at) {
            return unloaded ? Optional.empty() : Optional.of(blocks.getOrDefault(at, "Empty"));
        }

        @Override
        public Put put(BlockSpot at, String block, int rotation) {
            if (unloaded) {
                return Put.WAIT;
            }
            return blocks.merge(at, block, (old, next) -> old).equals(block) ? Put.DONE : Put.OCCUPIED;
        }
    };

    private final CampStore store = new CampStore() {
        @Override
        public List<Camp> load() {
            return List.copyOf(files.values());
        }

        @Override
        public boolean save(Camp camp) {
            if (!cannotSave) {
                files.put(camp.id(), camp);
            }
            return !cannotSave;
        }

        @Override
        public boolean delete(UUID id) {
            files.remove(id);
            return true;
        }
    };

    private final Settlers settlers = new Settlers() {
        @Override
        public Optional<Of> member(UUID body) {
            return Optional.empty();
        }

        @Override
        public boolean answeredFor(UUID body) {
            return false;
        }

        @Override
        public void aim(UUID member, UUID target) {}

        @Override
        public List<UUID> dead(UUID camp) {
            return List.of();
        }

        @Override
        public boolean embody(UUID id, BlockSpot home) {
            return false;
        }

        @Override
        public Optional<List<UUID>> reserve(int count) {
            return Optional.empty();
        }

        @Override
        public boolean settle(List<UUID> ids, Camp camp) {
            return true;
        }

        @Override
        public void release(List<UUID> ids) {}

        @Override
        public boolean delete(List<UUID> ids) {
            if (!cannotDeleteMembers) {
                // As the port says: an id with no record left counts as deleted.
                deletedMembers.addAll(ids);
            }
            return !cannotDeleteMembers;
        }
    };

    private final Lumber lumber = new Lumber(store, ground, () -> rules);
    private final Builder builder = new Builder(store, ground, () -> rules);
    private final CampLife life = new CampLife(store, new CampKinds(), lumber, () -> rules);
    private final CampAdmin admin = new CampAdmin(store, settlers, lumber, builder);

    private static Camp camp() {
        return Camp.founded(UUID.randomUUID(), "trork", "trork", CENTRE)
                .settled(List.of(new Member(new UUID(0, 1), "chief", Duration.ZERO, Duration.ZERO, 0)), List.of())
                .stored(Map.of(WOOD, 3));
    }

    private static BlockSpot up(int up) {
        return new BlockSpot("default", BASE.x(), BASE.y() + up, BASE.z());
    }

    /** A camp one block into a tree of three. */
    private Camp felling() {
        for (int i = 0; i < 3; i++) {
            blocks.put(up(i), WOOD);
        }
        var cells = List.of(Felling.Cell.of(up(2), WOOD), Felling.Cell.of(up(1), WOOD), Felling.Cell.of(up(0), WOOD));
        return lumber.work(lumber.fell(camp(), BASE, SAPLING, cells, false).orElseThrow(), 1);
    }

    private Camp stopped(boolean all, Camp camp) {
        if (all) {
            rules = rules.withProgress(false);
            return camp;
        }
        return admin.stop(camp).orElseThrow();
    }

    @Test
    void aStopFinishesTheFellingAndPlantsItsSaplingAndStartsNothingNew() {
        for (boolean all : new boolean[] {true, false}) {
            rules = TribeRules.standard();
            blocks.clear();
            Camp camp = stopped(all, felling());

            camp = lumber.work(camp, 16);

            assertThat(blocks).containsExactly(Map.entry(BASE, SAPLING));
            assertThat(camp.debts()).isEmpty();
            assertThat(lumber.fell(camp, BASE, SAPLING, List.of(), false)).isEmpty();
            assertThat(builder.plan(camp, HUT, Set.of())).isEmpty();
            assertThat(life.finished(camp, new UUID(0, 1))).isEqualTo(camp);
        }
    }

    @Test
    void aStoppedCampBanksNothingAndCatchesUpOnNothing() {
        Camp resting = camp().housed(List.of(), 1, Duration.ofHours(6));
        for (boolean all : new boolean[] {true, false}) {
            rules = TribeRules.standard();
            Camp camp = stopped(all, resting);

            camp = life.lived(camp, Duration.ofDays(30), false);

            assertThat(camp.work().banked()).isZero();
            assertThat(camp.rest()).isEqualTo(Duration.ofHours(6));
            assertThat(camp.members().getFirst().inCamp()).isZero();

            rules = TribeRules.standard();
            camp = all ? camp : admin.start(camp).orElseThrow();
            camp = life.lived(camp, Duration.ofMinutes(1), false);
            assertThat(camp.work().banked()).isEqualTo(Duration.ofMinutes(1));
            assertThat(camp.rest()).isEqualTo(Duration.ofHours(6).minusMinutes(1));
        }
    }

    @Test
    void stoppingAllAndStartingAllLeavesACampStoppedOnItsOwn() {
        Camp alone = admin.stop(camp()).orElseThrow();
        Camp other = camp();

        rules = rules.withProgress(false);
        assertThat(rules.runs(other)).isFalse();
        rules = rules.withProgress(true);

        assertThat(rules.runs(other)).isTrue();
        assertThat(rules.runs(alone)).isFalse();
        assertThat(files.get(alone.id()).state()).isEqualTo(Camp.State.STOPPED);
    }

    @Test
    void onlyARunningCampStopsAndOnlyAStoppedOneStarts() {
        Camp removing = admin.remove(camp()).orElseThrow();

        assertThat(admin.stop(removing)).isEmpty();
        assertThat(admin.start(removing)).isEmpty();
        assertThat(admin.start(camp())).isEmpty();
        cannotSave = true;
        assertThat(admin.stop(camp())).isEmpty();
        assertThat(admin.remove(camp())).isEmpty();
    }

    @Test
    void removalPaysWhatIsOwedAcrossARestartThenDeletesTheFileAndLeavesTheHuts() {
        Camp camp = felling();
        BlockSpot hut = new BlockSpot("default", 7, 64, 0);
        blocks.put(hut, WALL);
        camp = camp.housed(List.of(new Hut(0, 2, 2, 2)), 0, Duration.ZERO)
                .clearing(List.of(new Plant(new BlockSpot("default", -7, 64, 0), GRASS)));
        unloaded = true;
        camp = admin.remove(camp).orElseThrow();

        camp = admin.clearUp(camp, 16).orElseThrow();
        assertThat(deletedMembers).containsExactly(new UUID(0, 1));
        assertThat(camp.members()).isEmpty();
        assertThat(camp.store()).isEmpty();
        assertThat(files).containsKey(camp.id());

        // A restart: only the file is left.
        camp = files.get(camp.id()).restarted();
        unloaded = false;
        camp = admin.clearUp(camp, 16).orElseThrow();

        assertThat(blocks)
                .containsEntry(BASE, SAPLING)
                .containsEntry(new BlockSpot("default", -7, 64, 0), GRASS)
                .containsEntry(hut, WALL)
                .doesNotContainKeys(up(1), up(2));
        assertThat(files).as("the tree is looked at again before the file goes").containsKey(camp.id());

        camp = life.lived(camp, Duration.ofMinutes(5), true);
        assertThat(admin.clearUp(camp, 16)).isEmpty();
        assertThat(files).isEmpty();
        assertThat(blocks).containsEntry(hut, WALL);
    }

    @Test
    void membersThatCannotBeDeletedKeepTheFile() {
        Camp camp = admin.remove(camp()).orElseThrow();
        cannotDeleteMembers = true;

        assertThat(admin.clearUp(camp, 16))
                .hasValueSatisfying(left -> assertThat(left.members()).hasSize(1));
        assertThat(files).containsKey(camp.id());
    }

    @Test
    void removalGoesOnWhenACrashAskedForTheSameMembersTwice() {
        unloaded = true;
        Camp camp =
                admin.remove(camp().clearing(List.of(new Plant(CENTRE, GRASS)))).orElseThrow();
        cannotSave = true;
        admin.clearUp(camp, 16);
        assertThat(deletedMembers).containsExactly(new UUID(0, 1));

        cannotSave = false;
        unloaded = false;
        Camp reloaded = files.get(camp.id()).restarted();
        assertThat(reloaded.members()).hasSize(1);

        assertThat(admin.clearUp(reloaded, 16)).isEmpty();
        assertThat(files).isEmpty();
    }

    @Test
    void aHutStoppedHalfWayIsFinishedAfterwards() {
        for (boolean all : new boolean[] {true, false}) {
            for (boolean restart : new boolean[] {false, true}) {
                for (boolean felledFirst : new boolean[] {true, false}) {
                    stoppedHalfWay(all, restart, felledFirst);
                }
            }
        }
    }

    /** @param felledFirst the plot's tree is down before the stop, or the stop comes while it is being felled */
    private void stoppedHalfWay(boolean all, boolean restart, boolean felledFirst) {
        String which = "all " + all + ", restart " + restart + ", felled first " + felledFirst;
        rules = TribeRules.standard();
        blocks.clear();
        files.clear();
        List<BlockSpot> spots = Hut.spots(CENTRE, 0, HUT);
        BlockSpot tree = spots.get(1);
        BlockSpot grass = spots.get(2);
        blocks.put(tree, WOOD);
        blocks.put(grass, GRASS);
        Camp camp = camp().settled(camp().members(), List.of(new Plant(grass, GRASS)));
        camp = builder.plan(camp, HUT, Set.of(tree)).orElseThrow();
        camp = lumber.fell(camp, tree, SAPLING, List.of(Felling.Cell.of(tree, WOOD)), true)
                .orElseThrow();
        if (felledFirst) {
            camp = lumber.work(camp, 16);
            camp = builder.work(camp, HUT, Set.of(), 1);
        }

        camp = stopped(all, camp);
        camp = builder.work(lumber.work(camp, 16), HUT, Set.of(), 16);
        assertThat(blocks).as(which).containsEntry(tree, SAPLING).containsEntry(grass, GRASS);
        assertThat(camp.cleared()).as(which).isEmpty();
        if (restart) {
            store.save(camp);
            camp = files.get(camp.id()).restarted();
        }
        rules = TribeRules.standard();
        camp = all ? camp : admin.start(camp).orElseThrow();
        for (int pass = 0; pass < 4; pass++) {
            camp = builder.work(lumber.work(camp, 16), HUT, Set.of(), 16);
        }

        assertThat(camp.huts()).as(which).singleElement().matches(Hut::finished);
        assertThat(camp.lost()).as(which).isZero();
        assertThat(camp.cleared()).as(which).isEmpty();
        assertThat(spots).as(which).allSatisfy(at -> assertThat(blocks).containsEntry(at, WALL));
        // Three in store and one felled, three paid.
        assertThat(camp.store()).as(which).containsEntry(WOOD, 1);
    }

    @Test
    void aCampThatIsNotBeingRemovedIsNotClearedUp() {
        Camp camp = camp();

        assertThat(admin.clearUp(camp, 16)).contains(camp);
        assertThat(deletedMembers).isEmpty();
    }

    @Test
    void whileClaimsCannotBeReadNothingIsStartedPaidOrPutBack() {
        Camp mid = felling();
        Camp planned = builder.plan(camp(), HUT, Set.of()).orElseThrow();
        Camp owing =
                admin.stop(camp().clearing(List.of(new Plant(CENTRE, GRASS)))).orElseThrow();
        Camp ruined = camp().housed(List.of(new Hut(1, 2, 2, 2)), 0, Duration.ZERO);
        Map<BlockSpot, String> before = Map.copyOf(blocks);
        claimsUnreadable = true;

        assertThat(lumber.work(mid, 16)).isEqualTo(mid);
        assertThat(lumber.fell(camp(), BASE, SAPLING, List.of(), false)).isEmpty();
        assertThat(builder.plan(camp(), HUT, Set.of())).isEmpty();
        assertThat(builder.work(planned, HUT, Set.of(), 16)).isEqualTo(planned);
        assertThat(builder.work(owing, HUT, Set.of(), 16)).isEqualTo(owing);
        assertThat(builder.check(ruined, HUT)).isEqualTo(ruined);
        Camp removing = owing.in(Camp.State.REMOVING);
        assertThat(admin.clearUp(removing, 16))
                .hasValueSatisfying(c -> assertThat(c.cleared()).hasSize(1));
        assertThat(blocks).isEqualTo(before);
    }

    @Test
    void aLowerLimitRemovesNothingThatIsThere() {
        Camp camp = camp().housed(List.of(new Hut(0, 2, 2, 2), new Hut(1, 2, 1, 1)), 0, Duration.ZERO);
        camp = life.lived(camp, Duration.ofMinutes(40), false);
        rules = rules.withHutLimit(0).withBanked(1).withMemberLimit(1);

        Camp after = life.lived(camp, Duration.ofMinutes(10), false);
        after = builder.check(builder.work(after, HUT, Set.of(), 16), List.of());

        assertThat(after.huts()).hasSize(2);
        assertThat(after.members()).hasSize(1);
        assertThat(after.work().banked()).isEqualTo(Duration.ofMinutes(40));
    }

    @Test
    void theHutLimitStopsNewPlans() {
        rules = rules.withHutLimit(1);
        Camp camp = camp().housed(List.of(new Hut(0, 2, 2, 2)), 0, Duration.ZERO);

        assertThat(builder.plan(camp, HUT, Set.of())).isEmpty();
        rules = rules.withHutLimit(2);
        assertThat(builder.plan(camp, HUT, Set.of())).isPresent();
    }

    @Test
    void removingTheOnlyTribeOfARaceIsRememberedAndRemovingOneOfTwoIsNot() {
        var file = new java.util.HashMap<String, Long>();
        LostTribes lost = new LostTribes(new net.ofatech.helixcore.domain.ports.LostStore() {
            @Override
            public java.util.Optional<java.util.Map<String, Long>> load() {
                return java.util.Optional.of(file);
            }

            @Override
            public boolean save(java.util.Map<String, Long> saved) {
                file.putAll(saved);
                return true;
            }
        });
        admin.remember(lost);
        var spot = new net.ofatech.controlcore.domain.model.block.BlockSpot("default", 0, 70, 0);
        Camp first = Camp.founded(java.util.UUID.randomUUID(), "trork", "trork", spot);
        Camp second = Camp.founded(java.util.UUID.randomUUID(), "trork", "trork", spot);
        store.save(first);
        store.save(second);

        admin.remove(first);
        assertThat(file).isEmpty();
        admin.remove(second);
        assertThat(file).containsEntry("trork", -1L);
        admin.dieOut(second);
        assertThat(file).containsEntry("trork", 0L);
    }
}
