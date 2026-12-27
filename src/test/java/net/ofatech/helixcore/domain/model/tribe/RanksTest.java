package net.ofatech.helixcore.domain.model.tribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.tribe.TribeRank.Right;
import org.junit.jupiter.api.Test;

class RanksTest {

    private final Ranks ranks = Ranks.standard();

    private static Member member(int id, String rank, int hoursInRank, int hoursInCamp, double merit) {
        return new Member(new UUID(0, id), rank, Duration.ofHours(hoursInRank), Duration.ofHours(hoursInCamp), merit);
    }

    private static List<String> held(List<Member> members) {
        return members.stream().map(Member::rank).toList();
    }

    @Test
    void aWarriorNeedsTenMeritAndThereAreThree() {
        var members = List.of(
                member(1, "worker", 1, 1, 9.9),
                member(2, "worker", 1, 1, 10),
                member(3, "worker", 1, 1, 11),
                member(4, "worker", 1, 1, 12),
                member(5, "worker", 1, 1, 13));

        assertThat(held(ranks.review(members))).containsExactly("worker", "worker", "warrior", "warrior", "warrior");
    }

    @Test
    void anElderNeedsFiftyMeritAndTwoDaysAndThereAreTwo() {
        var members = List.of(
                member(1, "worker", 1, 47, 90),
                member(2, "worker", 1, 48, 49),
                member(3, "warrior", 1, 48, 50),
                member(4, "worker", 1, 48, 60),
                member(5, "worker", 1, 48, 70));

        assertThat(held(ranks.review(members))).containsExactly("warrior", "warrior", "warrior", "elder", "elder");
    }

    @Test
    void aMemberUnderHalfItsNeedFallsOneRankAndTheChiefNever() {
        var members =
                List.of(member(1, "chief", 1, 1, 0), member(2, "elder", 1, 90, 20), member(3, "warrior", 1, 1, 4.9));

        assertThat(held(ranks.review(members))).containsExactly("chief", "warrior", "worker");
    }

    @Test
    void aPacksChiefDoesNotFallEvenWithAMeritNeed() {
        var open = new TribeRank("worker", Text.of("Worker"), 0, Set.of(Right.CUT), 0, Duration.ZERO, 0);
        var chief = new TribeRank("chief", Text.of("Chief"), 1, Set.of(Right.LEAD), 30, Duration.ZERO, 0);
        var members = List.of(member(1, "chief", 1, 1, 0));

        assertThat(held(new Ranks(List.of(open, chief)).review(members))).containsExactly("chief");
    }

    @Test
    void somebodyWhoJustRoseStaysThroughQuietRoundsAndFallsOnlyUnderHalf() {
        var members = ranks.review(List.of(member(1, "chief", 1, 1, 0), member(2, "worker", 1, 1, 10.1)));
        assertThat(held(members)).containsExactly("chief", "warrior");

        for (int hour = 0; hour < 48; hour++) {
            members = ranks.review(ranks.age(members, Duration.ofHours(1)));
            assertThat(held(members)).as("hour %s", hour).containsExactly("chief", "warrior");
        }

        assertThat(held(ranks.review(List.of(member(3, "warrior", 1, 1, 5))))).containsExactly("warrior");
        assertThat(held(ranks.review(List.of(member(3, "warrior", 1, 1, 4.9))))).containsExactly("worker");
    }

    @Test
    void timeAddsUpMeritHalvesInThreeDaysAndEachDayGivesOne() {
        var after = ranks.age(List.of(member(1, "worker", 0, 0, 40)), Duration.ofHours(72))
                .getFirst();

        assertThat(after.inCamp()).isEqualTo(Duration.ofHours(72));
        assertThat(after.inRank()).isEqualTo(Duration.ofHours(72));
        assertThat(after.merit()).isEqualTo(23);
    }

    @Test
    void theHeirIsOfTheHighestRankThenLongestInItThenInTheCampThenTheLowestId() {
        assertThat(heir(member(1, "worker", 90, 90, 0), member(2, "warrior", 1, 1, 0)))
                .isEqualTo(2);
        assertThat(heir(member(1, "elder", 1, 90, 0), member(2, "elder", 2, 2, 0)))
                .isEqualTo(2);
        assertThat(heir(member(1, "elder", 1, 1, 0), member(2, "elder", 1, 2, 0)))
                .isEqualTo(2);
        assertThat(heir(member(2, "elder", 1, 1, 0), member(1, "elder", 1, 1, 0)))
                .isEqualTo(1);
    }

    private long heir(Member... members) {
        return ranks.crown(List.of(members)).stream()
                .filter(m -> m.rank().equals("chief"))
                .findFirst()
                .orElseThrow()
                .id()
                .getLeastSignificantBits();
    }

    @Test
    void aLivingChiefIsNotReplaced() {
        var members = List.of(member(1, "chief", 0, 0, 0), member(2, "elder", 90, 90, 99));

        assertThat(ranks.crown(members)).isEqualTo(members);
    }

    @Test
    void aSetRankLastsAndANewChiefSendsTheOldOneToElder() {
        var members = List.of(member(1, "chief", 5, 5, 0), member(2, "worker", 5, 5, 0));

        var after = ranks.set(members, new UUID(0, 2), "chief");

        assertThat(held(after)).containsExactly("elder", "chief");
        assertThat(held(ranks.review(after))).containsExactly("elder", "chief");
        assertThat(held(ranks.review(ranks.age(after, Duration.ofHours(48))))).containsExactly("elder", "chief");

        var raised = ranks.set(members, new UUID(0, 2), "elder");
        assertThat(held(ranks.review(ranks.age(raised, Duration.ofHours(72))))).containsExactly("chief", "elder");
    }

    @Test
    void aFallIntoAFullRankGoesOneFurther() {
        var members = List.of(
                member(1, "elder", 1, 90, 20),
                member(2, "warrior", 1, 1, 10),
                member(3, "warrior", 1, 1, 10),
                member(4, "warrior", 1, 1, 10));

        assertThat(held(ranks.review(members))).containsExactly("worker", "warrior", "warrior", "warrior");
    }

    @Test
    void eachElderMakesTheCampWorkATenthFaster() {
        var members = List.of(member(1, "chief", 1, 1, 0), member(2, "elder", 1, 1, 0), member(3, "elder", 1, 1, 0));

        assertThat(ranks.pace(members)).isEqualTo(1.2);
    }

    @Test
    void warriorsGuardAndDoNotCutOrBuild() {
        Member warrior = member(1, "warrior", 1, 1, 0);

        assertThat(ranks.may(warrior, Right.GUARD)).isTrue();
        assertThat(ranks.may(warrior, Right.CUT)).isFalse();
        assertThat(ranks.may(warrior, Right.BUILD)).isFalse();
        assertThat(ranks.may(member(2, "worker", 1, 1, 0), Right.CUT)).isTrue();
    }

    @Test
    void aRankItsPackNoLongerHasCountsAsTheLowest() {
        assertThat(ranks.may(member(1, "shaman", 1, 1, 0), Right.CUT)).isTrue();
    }

    @Test
    void aKindNeedsOneChiefAtTheTopAndAnOpenRankAtTheBottom() {
        var open = new TribeRank("worker", Text.of("Worker"), 0, Set.of(Right.CUT), 0, Duration.ZERO, 0);
        var chief = new TribeRank("chief", Text.of("Chief"), 1, Set.of(Right.LEAD), 0, Duration.ZERO, 0);

        assertThatThrownBy(() -> new Ranks(List.of(chief))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> new Ranks(List.of(open))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> new Ranks(List.of(chief, open))).isInstanceOf(RuntimeException.class);
        assertThat(new Ranks(List.of(open, chief)).ranks()).hasSize(2);
    }

    @Test
    void aTownStillHasOneChiefWhoGuards() {
        TribeRank open = Ranks.standard().ranks().getFirst();
        TribeRank chief = Ranks.standard().ranks().getLast();
        TribeRank guarding = new TribeRank(
                chief.id(),
                chief.name(),
                1,
                java.util.Set.of(TribeRank.Right.LEAD, TribeRank.Right.GUARD),
                0,
                java.time.Duration.ZERO,
                0);

        Ranks ranks = new Ranks(java.util.List.of(open, guarding));

        org.assertj.core.api.Assertions.assertThatCode(ranks::town).doesNotThrowAnyException();
        assertThat(ranks.town().ranks()).containsExactly(open, guarding);
    }
}
