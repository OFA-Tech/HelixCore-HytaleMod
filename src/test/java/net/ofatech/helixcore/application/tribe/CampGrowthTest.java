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
import net.ofatech.helixcore.domain.model.tribe.Bush;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Growth;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.HutDesign;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.TribeGround;
import org.junit.jupiter.api.Test;

class CampGrowthTest {

    private static final BlockSpot CENTRE = new BlockSpot("default", 0, 64, 0);
    private static final BlockSpot BUSH = new BlockSpot("default", 20, 64, 0);
    private static final Bush BERRY = Bush.BERRY;

    private final Map<UUID, Camp> files = new HashMap<>();
    private final Map<BlockSpot, String> blocks = new HashMap<>();
    private final List<UUID> settled = new ArrayList<>();
    private final List<UUID> joined = new ArrayList<>();
    private Optional<UUID> wild = Optional.empty();
    private boolean full;
    private TribeRules rules = TribeRules.standard();

    private final CampStore store = new CampStore() {
        @Override
        public List<Camp> load() {
            return List.copyOf(files.values());
        }

        @Override
        public boolean save(Camp camp) {
            files.put(camp.id(), camp);
            return true;
        }

        @Override
        public void keep(Camp camp) {
            files.put(camp.id(), camp);
        }

        @Override
        public boolean delete(UUID id) {
            files.remove(id);
            return true;
        }

        @Override
        public void died(Camp camp, List<UUID> members) {}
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
        public Optional<List<UUID>> reserve(int count) {
            return Optional.empty();
        }

        @Override
        public boolean settle(List<UUID> ids, Camp camp) {
            if (!full) {
                settled.addAll(ids);
            }
            return !full;
        }

        @Override
        public boolean settle(UUID id, Camp camp, UUID body) {
            joined.add(body);
            return !full;
        }

        @Override
        public Optional<UUID> wanderer(BlockSpot centre, String role, int radius) {
            return wild;
        }

        @Override
        public void release(List<UUID> ids) {}

        @Override
        public List<UUID> dead(UUID camp) {
            return List.of();
        }

        @Override
        public boolean embody(UUID id, BlockSpot home) {
            return true;
        }

        @Override
        public boolean delete(List<UUID> ids) {
            return true;
        }
    };

    private final TribeGround ground = new TribeGround() {
        @Override
        public boolean claimsUnreadable() {
            return false;
        }

        @Override
        public Optional<String> block(BlockSpot at) {
            return Optional.of(blocks.getOrDefault(at, "Empty"));
        }

        @Override
        public Cut cut(BlockSpot at, String block) {
            return blocks.remove(at, block) ? new Cut.Taken(Map.of(BERRY.food(), 2)) : new Cut.Gone();
        }

        @Override
        public Put put(BlockSpot at, String block, int rotation) {
            blocks.put(at, block);
            return Put.DONE;
        }
    };

    private final Lumber lumber = new Lumber(store, ground, () -> rules);
    private final CampLooks looks =
            new CampLooks(role -> true, prefab -> Optional.empty(), List::of, (message, error) -> {});
    private final CampGrowth growth =
            new CampGrowth(store, settlers, ground, lumber, new CampKinds(), looks, () -> rules);

    private static Camp camp(int members, int huts, int food) {
        List<Member> all = new ArrayList<>();
        for (int i = 0; i < members; i++) {
            all.add(new Member(new UUID(0, i + 1), "worker", Duration.ZERO, Duration.ZERO, 0));
        }
        List<Hut> standing = new ArrayList<>();
        for (int i = 0; i < huts; i++) {
            standing.add(new Hut(i, 2, 2, 2));
        }
        Camp camp = Camp.founded(UUID.randomUUID(), "trork", "trork", CENTRE).settled(all, List.of());
        camp = camp.housed(standing, 0, Duration.ZERO).with(Map.of(BERRY.food(), food));
        return camp.grown(camp.growth().waited(Growth.BETWEEN_MEMBERS));
    }

    private static int food(Camp camp) {
        return camp.store().getOrDefault(BERRY.food(), 0);
    }

    @Test
    void aVillageWithFourHutsAndSixteenMembersBecomesATown() {
        Camp grown = growth.grow(village(camp(16, 4, 0)));

        assertThat(grown.growth().town()).isTrue();
        assertThat(files.get(grown.id()).growth().town()).isTrue();
    }

    @Test
    void aVillageShortOfAHutOrAMemberIsNoTown() {
        assertThat(growth.grow(village(camp(16, 3, 0))).growth().town()).isFalse();
        assertThat(growth.grow(village(camp(15, 4, 0))).growth().town()).isFalse();
    }

    @Test
    void aTownStaysOneAfterItsLosses() {
        Camp town = growth.grow(village(camp(16, 4, 0)));

        Camp after = growth.grow(town.settled(List.of(), List.of()).housed(List.of(), 0, Duration.ZERO));

        assertThat(after.growth().town()).isTrue();
    }

    @Test
    void noTownWhileItIsSwitchedOffOrAModSaysNo() {
        growth.towns(camp -> false);

        assertThat(growth.grow(village(camp(16, 4, 0))).growth().town()).isFalse();
    }

    @Test
    void everyCopyOfATownsGrowthKeepsIt() {
        Growth town = Growth.NONE.toTown();

        assertThat(List.of(
                        town.learned(1),
                        town.toVillage(),
                        town.waited(Duration.ofMinutes(1)),
                        town.noting(List.of()),
                        town.expecting(new UUID(1, 1)),
                        town.arrived()))
                .allMatch(Growth::town);
    }

    private static Camp village(Camp camp) {
        return camp.grown(camp.growth().toVillage());
    }

    @Test
    void aMemberCostsTenFoodAndStartsTheWaitAgain() {
        Camp grown = growth.grow(camp(2, 1, 11));

        assertThat(grown.members()).hasSize(3);
        assertThat(grown.members().getLast().rank()).isEqualTo("worker");
        assertThat(food(grown)).isEqualTo(1);
        assertThat(grown.growth().sinceMember()).isZero();
        assertThat(grown.growth().arriving()).isNull();
        assertThat(settled).containsExactly(grown.members().getLast().id());
    }

    @Test
    void aWildCreatureNearbyJoinsInsteadOfOneBeingBorn() {
        wild = Optional.of(new UUID(7, 7));

        assertThat(growth.grow(camp(2, 1, 10)).members()).hasSize(3);
        assertThat(joined).containsExactly(new UUID(7, 7));
        assertThat(settled).isEmpty();
    }

    @Test
    void aBefriendedCampTakesNobodyWhileItsGroupHasNoRoom() {
        Camp tied = camp(2, 1, 10).tied(new Camp.Tie("g", new UUID(1, 1), 0));
        boolean[] room = {false};
        growth.room(group -> room[0] || !group.equals("g"));

        assertThat(growth.grow(tied).members()).hasSize(2);
        room[0] = true;
        assertThat(growth.grow(tied).members()).hasSize(3);
    }

    @Test
    void nobodyComesWithoutFoodAPlaceAHutOrTheWait() {
        assertThat(growth.grow(camp(2, 1, 9)).members()).hasSize(2);
        assertThat(growth.grow(camp(4, 1, 10)).members()).hasSize(4);
        assertThat(growth.grow(camp(2, 0, 10)).members()).hasSize(2);
        Camp early = camp(2, 1, 10);
        early = early.grown(early.growth().arrived().waited(Growth.BETWEEN_MEMBERS.minusSeconds(1)));
        assertThat(growth.grow(early).members()).hasSize(2);
        rules = TribeRules.standard().withHutLimit(2);
        assertThat(growth.grow(camp(8, 2, 10).grown(Growth.NONE.waited(Growth.BETWEEN_MEMBERS)))
                        .members())
                .as("eight in two huts is a village, with places for no more than its huts hold")
                .hasSize(8);
    }

    @Test
    void aRefusedRecordCostsNoFood() {
        full = true;
        Camp same = growth.grow(camp(2, 1, 10));

        assertThat(same.members()).hasSize(2);
        assertThat(food(same)).isEqualTo(10);
        assertThat(same.growth().arriving()).isNull();
    }

    @Test
    void aMemberLeftHalfMadeByARestartIsFinished() {
        Camp camp = camp(2, 1, 10);
        UUID coming = new UUID(3, 3);

        Camp grown = growth.grow(camp.grown(camp.growth().expecting(coming)));

        assertThat(grown.members()).extracting(Member::id).endsWith(coming);
        assertThat(food(grown)).isZero();
    }

    @Test
    void twoHutsAndEightMembersMakeAVillageForGood() {
        assertThat(growth.grow(camp(7, 2, 0)).growth().village()).isFalse();
        assertThat(growth.grow(camp(8, 1, 0)).growth().village()).isFalse();
        Camp village = growth.grow(camp(8, 2, 0));
        assertThat(village.growth().village()).isTrue();
        assertThat(growth.grow(village.settled(village.members().subList(0, 3), List.of()))
                        .growth()
                        .village())
                .isTrue();
        assertThat(rules.hutsFor(village)).isEqualTo(4);
        assertThat(rules.membersFor(village)).isEqualTo(16);
    }

    @Test
    void aTownHasSixHutsAndTwentyFourMembersAndNeverLessThanAVillage() {
        Camp camp = camp(16, 4, 0);
        Camp town = camp.grown(camp.growth().toVillage().toTown());

        assertThat(rules.hutsFor(town)).isEqualTo(6);
        assertThat(rules.membersFor(town)).isEqualTo(24);
        TribeRules bigVillages =
                new TribeRules(true, true, java.util.Set.of(), 30, 200, 64, 4, 8, 2, 3, 48, 5, 6, 32, 8, 24, 6);
        assertThat(bigVillages.membersFor(town)).isEqualTo(32);
        assertThat(bigVillages.hutsFor(town)).isEqualTo(8);
    }

    @Test
    void aTownGrowsPastAVillageUpToItsOwnLimit() {
        Camp at16 = camp(16, 6, 10);
        Camp at24 = camp(24, 6, 10);

        assertThat(growth.grow(at16.grown(at16.growth().toVillage().toTown())).members())
                .hasSize(17);
        assertThat(growth.grow(at24.grown(at24.growth().toVillage().toTown())).members())
                .hasSize(24);
    }

    @Test
    void aBefriendedTownStaysWithinItsGroupsRoom() {
        Camp camp = camp(16, 6, 10);
        Camp town = camp.grown(camp.growth().toVillage().toTown()).tied(new Camp.Tie("g", new UUID(1, 1), 0));
        growth.room(group -> false);

        assertThat(growth.grow(town).members()).hasSize(16);
    }

    @Test
    void noTwoOfATownsEightPlotsTouch() {
        for (int reach : new int[] {5, 6, 8}) {
            for (int one = 0; one < Hut.TOWN_PLOTS; one++) {
                for (int other = one + 1; other < Hut.TOWN_PLOTS; other++) {
                    BlockSpot a = Hut.middle(CENTRE, one, reach);
                    BlockSpot b = Hut.middle(CENTRE, other, reach);
                    assertThat(Math.abs(a.x() - b.x()) > 2 * reach || Math.abs(a.z() - b.z()) > 2 * reach)
                            .as("plots %s and %s at reach %s", one, other, reach)
                            .isTrue();
                }
            }
        }
    }

    @Test
    void aRipeBushIsPickedAndPutBackUnripe() {
        blocks.put(BUSH, BERRY.ripe());
        Camp camp = growth.note(camp(2, 1, 0), List.of(BUSH));

        Camp done = lumber.work(growth.pick(camp).orElseThrow(), 8);

        assertThat(food(done)).isEqualTo(2);
        assertThat(blocks).containsEntry(BUSH, BERRY.block());
        assertThat(done.debts()).isEmpty();
    }

    @Test
    void anUnripePlacedOrTilledBushOrAFullLarderIsLeft() {
        Camp camp = growth.note(camp(2, 1, 0), List.of(BUSH));
        blocks.put(BUSH, BERRY.block());
        assertThat(growth.pick(camp)).isEmpty();
        blocks.put(BUSH, BERRY.ripe());
        assertThat(growth.pick(camp.noted(BUSH))).isEmpty();
        assertThat(growth.pick(camp.with(Map.of(BERRY.food(), 10)))).isEmpty();
        blocks.put(new BlockSpot("default", 20, 63, 0), "Soil_Dirt_Tilled");
        assertThat(growth.pick(camp)).isEmpty();
    }

    @Test
    void aStoreFullOfOtherThingsStillTakesFood() {
        Camp camp = camp(2, 1, 0);
        for (int i = 0; i < 40; i++) {
            camp = camp.with(Map.of("Wood_" + i + "_Trunk", 1));
        }
        assertThat(food(camp.with(Map.of(BERRY.food(), 2)))).isZero();
        camp = camp(2, 1, 0);
        for (int i = 0; i < 40; i++) {
            camp = camp.with(Map.of("Thing_" + i, 5));
        }
        Camp fed = camp.with(Map.of(BERRY.food(), 2));
        assertThat(food(fed)).isEqualTo(2);
        assertThat(food(fed.with(Map.of("Wood_Oak_Trunk", 1)))).isEqualTo(2);
    }

    @Test
    void theNorthAndSouthPlotsTouchNoEastOrWestHut() {
        for (int reach : new int[] {5, 8}) {
            for (int side = 0; side < 2; side++) {
                for (int far = 2; far < 4; far++) {
                    BlockSpot a = Hut.middle(CENTRE, side, reach);
                    BlockSpot b = Hut.middle(CENTRE, far, reach);
                    assertThat(Math.abs(a.x() - b.x()) > 2 * reach || Math.abs(a.z() - b.z()) > 2 * reach)
                            .isTrue();
                }
            }
        }
    }

    @Test
    void aBiggerHutHousesMoreAndAnUnfinishedOneStillHousesItsOldNumber() {
        looks.learning("mypack:kobold", 1, List.of(new HutDesign("Hall", 0, 6)), "kobolds.json");

        assertThat(growth.grow(kobold(camp(4, 1, 10), new Hut(0, 2, 2, 2, true, "Hall")))
                        .members())
                .hasSize(5);
        assertThat(growth.grow(kobold(camp(4, 1, 10), new Hut(0, 2, 0, 0, false, "Hall", "")))
                        .members())
                .hasSize(4);
        assertThat(growth.grow(kobold(camp(3, 1, 10), new Hut(0, 2, 0, 0, false, "Hall", "")))
                        .members())
                .hasSize(4);
    }

    private static Camp kobold(Camp camp, Hut hut) {
        Camp other = Camp.founded(camp.id(), "trork", "mypack:kobold", CENTRE)
                .settled(camp.members(), List.of())
                .stored(camp.store())
                .housed(List.of(hut), 0, Duration.ZERO);
        return other.grown(camp.growth());
    }

    @Test
    void aCampThatKnowsFiftyPaysEightBerriesForAMember() {
        Camp young = camp(2, 1, 8);
        young = young.grown(young.growth().learned(49.9));
        Camp learnt = young.grown(young.growth().learned(0.1));

        assertThat(growth.grow(young).members()).hasSize(2);
        Camp grown = growth.grow(learnt);
        assertThat(grown.members()).hasSize(3);
        assertThat(food(grown)).isZero();
        Camp stocked = camp(2, 1, 10);
        assertThat(food(growth.grow(stocked.grown(stocked.growth().learned(50)))))
                .isEqualTo(2);
    }

    @Test
    void aCampThatKnowsFiftyStopsForagingAtEightBerries() {
        Camp camp = growth.note(camp(2, 1, 8), List.of(BUSH));
        blocks.put(BUSH, BERRY.ripe());

        assertThat(growth.pick(camp)).isPresent();
        assertThat(growth.pick(camp.grown(camp.growth().learned(50)))).isEmpty();
    }
}
