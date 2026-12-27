package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Growth;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.TribeGround;
import org.junit.jupiter.api.Test;

class CampLifeTest {

    private static final Duration HOUR = Duration.ofHours(1);

    private static final class Saved implements CampStore {
        private boolean works = true;
        private Camp last;

        @Override
        public List<Camp> load() {
            return List.of();
        }

        @Override
        public boolean save(Camp camp) {
            last = works ? camp : last;
            return works;
        }

        @Override
        public boolean delete(UUID id) {
            return true;
        }
    }

    private final Saved store = new Saved();
    private final CampLife life = new CampLife(
            store, new CampKinds(), new Lumber(store, new NoGround(), TribeRules::standard), TribeRules::standard);

    private static final class NoGround implements TribeGround {
        @Override
        public Cut cut(BlockSpot at, String block) {
            return new Cut.Wait();
        }

        @Override
        public Optional<String> block(BlockSpot at) {
            return Optional.empty();
        }

        @Override
        public Put put(BlockSpot at, String block, int rotation) {
            return Put.WAIT;
        }
    }

    private static Member member(int id, String rank, double merit) {
        return new Member(new UUID(0, id), rank, Duration.ZERO, Duration.ZERO, merit);
    }

    private static Camp camp(Member... members) {
        return Camp.founded(new UUID(1, 1), "trork", "trork", new BlockSpot("default", 0, 64, 0))
                .settled(List.of(members), List.of());
    }

    private static BlockSpot tree(int n) {
        return new BlockSpot("default", 20 + n, 64, 0);
    }

    private static List<String> held(Camp camp) {
        return camp.members().stream().map(Member::rank).toList();
    }

    private static double merit(Camp camp) {
        return camp.members().getFirst().merit();
    }

    @Test
    void theRankRoundRunsOnceAnHourOfTheCampsOwnRunningTime() {
        Camp camp = camp(member(1, "chief", 0), member(2, "worker", 20));

        camp = life.lived(camp, Duration.ofMinutes(59), true);
        assertThat(held(camp)).containsExactly("chief", "worker");
        assertThat(camp.members().get(1).merit()).isEqualTo(20);

        camp = life.lived(camp, Duration.ofMinutes(1), true);
        assertThat(held(camp)).containsExactly("chief", "warrior");
        assertThat(camp.members().get(1).inCamp()).isEqualTo(HOUR);
    }

    @Test
    void aTownHasTwiceTheWarriorPlacesAndNoMoreElders() {
        Member[] members = new Member[11];
        members[0] = member(100, "chief", 0);
        for (int i = 1; i < members.length; i++) {
            members[i] = new Member(new UUID(0, i), "worker", Duration.ZERO, Duration.ofHours(100), 100);
        }
        Camp village = camp(members);
        village = village.grown(village.growth().toVillage());

        assertThat(held(life.lived(village, HOUR, true)))
                .filteredOn("warrior"::equals)
                .hasSize(3);
        List<String> town = held(life.lived(village.grown(village.growth().toTown()), HOUR, true));
        assertThat(town).filteredOn("warrior"::equals).hasSize(6);
        assertThat(town).filteredOn("elder"::equals).hasSize(2);
        assertThat(town).filteredOn("chief"::equals).hasSize(1);
    }

    @Test
    void seventyTwoHoursHalveMerit() {
        Camp camp = camp(member(1, "worker", 0));
        camp = camp(member(2, "chief", 0), member(1, "worker", 1000));

        camp = life.lived(camp, Duration.ofHours(72), true);

        // 500 of the 1000, and about two more for three days in the camp.
        assertThat(camp.members().stream().filter(m -> !m.rank().equals("chief")))
                .singleElement()
                .satisfies(m -> assertThat(m.merit()).isBetween(502.0, 503.0));
    }

    @Test
    void aStoppedCampMovesNobodyAndBanksNothingButStillNamesAnHeir() {
        Camp stopped = camp(member(1, "elder", 0), member(2, "worker", 90)).in(Camp.State.STOPPED);

        Camp after = life.lived(stopped, Duration.ofDays(30), false);

        assertThat(held(after)).containsExactly("chief", "worker");
        assertThat(after.members().get(1).merit()).isEqualTo(90);
        assertThat(after.members().get(1).inCamp()).isZero();
        assertThat(after.work().banked()).isZero();
    }

    @Test
    void unloadedLandOnlyBanksWorkTimeAndNoMoreThanFiveFellings() {
        Camp camp = life.note(camp(), tree(1));

        Camp after = life.lived(camp, CampLife.FELLING, false);
        assertThat(after.work().banked()).isEqualTo(CampLife.FELLING);

        after = life.lived(after, Duration.ofDays(30), false);
        assertThat(after.work().banked()).isEqualTo(CampLife.FELLING.multipliedBy(5));
        assertThat(after.store()).isEmpty();
        assertThat(after.debts()).isEmpty();
        assertThat(after.huts()).isEmpty();
        assertThat(after.work().trees()).containsExactly(tree(1));
    }

    @Test
    void loadedLandBanksNothingAndEldersMakeUnloadedWorkFaster() {
        assertThat(life.lived(camp(), HOUR, true).work().banked()).isZero();

        Camp elders = camp(member(1, "chief", 0), member(2, "elder", 60), member(3, "elder", 60));

        assertThat(life.lived(elders, Duration.ofMinutes(10), false).work().banked())
                .isEqualTo(Duration.ofMinutes(12));
    }

    @Test
    void aRunningCampsWaitForAMemberStopsAtOneMembersAwayFromItsLand() {
        assertThat(life.lived(camp(), HOUR, true).growth().sinceMember()).isEqualTo(HOUR);
        assertThat(life.lived(camp(), HOUR, false).growth().sinceMember()).isEqualTo(Growth.BETWEEN_MEMBERS);
        assertThat(life.lived(camp().in(Camp.State.STOPPED), HOUR, true)
                        .growth()
                        .sinceMember())
                .isZero();
    }

    @Test
    void aCampNotesAtMostThirtyTwoTreesEachOnce() {
        Camp camp = camp();
        for (int i = 0; i < 40; i++) {
            camp = life.note(life.note(camp, tree(i)), tree(i));
        }

        assertThat(camp.work().trees()).hasSize(32).doesNotHaveDuplicates();
    }

    @Test
    void savedTimeIsSpentOnlyOnANotedTreeThatIsStillThere() {
        var cells = List.of(Felling.Cell.of(tree(1), "Wood_Oak_Trunk"));
        Camp camp = life.lived(life.note(life.note(camp(), tree(1)), tree(2)), CampLife.FELLING, false);

        assertThat(life.fellSaved(camp, tree(9), "sapling", cells, false))
                .as("never noted")
                .isEmpty();
        Camp none = life.noTree(camp, tree(2));
        assertThat(none.work().banked()).isEqualTo(CampLife.FELLING);
        assertThat(none.work().trees()).containsExactly(tree(1));
        assertThat(none.store()).isEmpty();

        Camp felling = life.fellSaved(none, tree(1), "sapling", cells, false).orElseThrow();
        assertThat(felling.work().banked()).isZero();
        assertThat(felling.work().trees()).isEmpty();
        assertThat(felling.debts()).hasSize(1);
        assertThat(store.last).isEqualTo(felling);
        assertThat(felling.store()).as("wood comes from the cut, not the time").isEmpty();
    }

    @Test
    void withoutAWholeFellingSavedOrASaveNothingIsStarted() {
        var cells = List.of(Felling.Cell.of(tree(1), "Wood_Oak_Trunk"));
        Camp camp = life.lived(life.note(camp(), tree(1)), CampLife.FELLING.minusSeconds(1), false);
        assertThat(life.fellSaved(camp, tree(1), "sapling", cells, false)).isEmpty();

        camp = life.lived(camp, Duration.ofSeconds(1), false);
        store.works = false;
        assertThat(life.fellSaved(camp, tree(1), "sapling", cells, false)).isEmpty();
    }

    @Test
    void finishedWorkEarnsMeritAndAStoppedCampEarnsNone() {
        Camp camp = camp(member(1, "worker", 0));

        assertThat(merit(life.finished(camp, new UUID(0, 1)))).isEqualTo(1);
        assertThat(merit(life.finished(camp.in(Camp.State.STOPPED), new UUID(0, 1))))
                .isZero();
        assertThat(life.finished(camp, new UUID(0, 9))).isEqualTo(camp);
    }

    @Test
    void defendingEarnsMeritOnlyAgainstACreatureThatIsNobodys() {
        Camp camp = camp(member(1, "warrior", 0));
        UUID id = new UUID(0, 1);

        UUID wolf = new UUID(2, 1);

        assertThat(merit(life.defended(camp, id, wolf, true, true)))
                .as("a player's")
                .isZero();
        assertThat(merit(life.defended(camp, id, wolf, false, false)))
                .as("not attacking")
                .isZero();
        assertThat(merit(life.defended(camp, id, wolf, true, false))).isEqualTo(1);
    }

    @Test
    void eachMemberEarnsOnceForEachAttackingCreature() {
        Camp camp = camp(member(1, "warrior", 0), member(2, "warrior", 0));
        UUID first = new UUID(0, 1);
        UUID second = new UUID(0, 2);
        UUID wolf = new UUID(2, 1);

        for (int hit = 0; hit < 5; hit++) {
            camp = life.defended(camp, first, wolf, true, false);
        }
        assertThat(merit(camp)).isEqualTo(1);
        camp = life.defended(camp, first, new UUID(2, 2), true, false);
        assertThat(merit(camp)).isEqualTo(2);
        camp = life.defended(camp, second, wolf, true, false);
        assertThat(camp.members()).extracting(Member::merit).containsExactly(2.0, 1.0);
    }

    @Test
    void theMemoryOfWhoHitWhatIsBounded() {
        Camp camp = camp(member(1, "warrior", 0));
        UUID id = new UUID(0, 1);

        for (int creature = 0; creature <= 1000; creature++) {
            camp = life.defended(camp, id, new UUID(2, creature), true, false);
        }

        assertThat(merit(life.defended(camp, id, new UUID(2, 1000), true, false)))
                .as("remembered")
                .isEqualTo(1001);
        assertThat(merit(life.defended(camp, id, new UUID(2, 0), true, false)))
                .as("the oldest is forgotten")
                .isEqualTo(1002);
    }

    @Test
    void membersEqualInEverythingButTheIdAlwaysGiveTheSameHeir() {
        List<Member> equal =
                new ArrayList<>(List.of(member(3, "elder", 0), member(1, "elder", 0), member(2, "elder", 0)));
        for (int turn = 0; turn < equal.size(); turn++) {
            Camp after = life.lived(camp(equal.toArray(Member[]::new)), Duration.ZERO, true);

            assertThat(after.members().stream().filter(m -> m.rank().equals("chief")))
                    .extracting(Member::id)
                    .containsExactly(new UUID(0, 1));
            equal.add(equal.removeFirst());
        }
    }

    @Test
    void aChiefAloneStaysChiefThroughEveryRound() {
        Camp camp = camp(member(1, "chief", 0));

        assertThat(held(life.lived(camp, Duration.ofDays(30), true))).containsExactly("chief");
        assertThat(held(life.lived(camp(member(1, "worker", 0)), Duration.ZERO, true)))
                .as("the only member takes over")
                .containsExactly("chief");
        assertThat(life.lived(camp(), HOUR, true).members()).isEmpty();
    }

    @Test
    void aCampThatKnowsAHundredAndFiftyHasOneMoreWarriorPlaceAlsoAsATown() {
        Member[] members = new Member[12];
        members[0] = member(100, "chief", 0);
        for (int i = 1; i < members.length; i++) {
            members[i] = new Member(new UUID(0, i), "worker", Duration.ZERO, Duration.ofHours(100), 100);
        }
        Camp village = camp(members);
        village = village.grown(village.growth().toVillage().learned(149.9));

        assertThat(held(life.lived(village, HOUR, true)))
                .filteredOn("warrior"::equals)
                .hasSize(3);
        Camp learnt = village.grown(village.growth().learned(0.1));
        List<String> ranks = held(life.lived(learnt, HOUR, true));
        assertThat(ranks).filteredOn("warrior"::equals).hasSize(4);
        assertThat(ranks).filteredOn("elder"::equals).hasSize(2);
        assertThat(ranks).filteredOn("chief"::equals).hasSize(1);
        assertThat(held(life.lived(learnt.grown(learnt.growth().toTown()), HOUR, true)))
                .filteredOn("warrior"::equals)
                .hasSize(7);
    }
}
