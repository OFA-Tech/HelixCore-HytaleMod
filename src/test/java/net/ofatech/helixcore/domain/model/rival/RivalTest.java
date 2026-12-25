package net.ofatech.helixcore.domain.model.rival;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.rival.Rival.State;
import org.junit.jupiter.api.Test;

class RivalTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final Instant LATER = NOW.plus(Duration.ofDays(1));
    private static final UUID ID = new UUID(0, 1);
    private static final UUID BODY = new UUID(0, 2);
    private static final PlayerId ANA = PlayerId.of(new UUID(0, 3));
    private static final Map<String, Double> BURNT = Map.of("Fire", 30.0, "Physical", 10.0);
    private static final RivalKind KIND = new RivalKind(
            0.25, 2, List.of("Grak"), Map.of("Fire", "the Burned", "Physical", "the Cut"), Map.of(), List.of());

    private static Rival made(int level) {
        return Rival.made(ID, ANA, "Example_Role", "Grak", level, NOW);
    }

    private static Rival out() {
        return made(10).coming(LATER).out(BODY, 10, LATER);
    }

    @Test
    void aNewRivalIsAwayWithNothingBehindIt() {
        Rival rival = made(7);

        assertThat(rival.state()).isEqualTo(new State.Away());
        assertThat(rival.level()).isEqualTo(7);
        assertThat(rival.scars()).isEmpty();
        assertThat(rival.wins()).isZero();
        assertThat(rival.escapes()).isZero();
        assertThat(rival.lastSeen()).isEqualTo(NOW);
    }

    @Test
    void itIsAnnouncedAndThenComes() {
        Rival coming = made(10).coming(LATER);
        assertThat(coming.state()).isEqualTo(new State.Coming(LATER));

        Rival out = coming.out(BODY, 10, LATER);
        assertThat(out.state()).isEqualTo(new State.Out(BODY, false));
        assertThat(out.lastSeen()).isEqualTo(LATER);
    }

    @Test
    void itCannotComeUnannouncedOrTwice() {
        assertThat(made(10).out(BODY, 10, LATER)).isEqualTo(made(10));
        assertThat(out().coming(LATER)).isEqualTo(out());
        assertThat(out().out(new UUID(0, 9), 10, LATER)).isEqualTo(out());
    }

    @Test
    void losingTheTrailDoesNotCountAsBeingSeen() {
        Rival back = made(10).coming(LATER).left(LATER);

        assertThat(back).isEqualTo(made(10));
    }

    @Test
    void leavingAVisitChangesOnlyWhenItWasSeen() {
        Rival back = out().fought().left(LATER.plusSeconds(60));

        assertThat(back.state()).isEqualTo(new State.Away());
        assertThat(back.lastSeen()).isEqualTo(LATER.plusSeconds(60));
        assertThat(back.level()).isEqualTo(10);
        assertThat(back.wins()).isZero();
        assertThat(back.escapes()).isZero();
        assertThat(back.scars()).isEmpty();
    }

    @Test
    void killingItsPlayerIsAWinAndALevel() {
        Rival won = out().won(LATER);

        assertThat(won.state()).isEqualTo(new State.Away());
        assertThat(won.wins()).isEqualTo(1);
        assertThat(won.level()).isEqualTo(11);
        assertThat(won.lastSeen()).isEqualTo(LATER);
        assertThat(made(10).won(LATER)).as("only during a visit").isEqualTo(made(10));
    }

    @Test
    void itEscapesTwiceAndThenDiesForGood() {
        Rival first = out().fought().struckDown(2, BURNT, LATER);
        assertThat(first.state()).isEqualTo(new State.Away());
        assertThat(first.escapes()).isEqualTo(1);
        assertThat(first.level()).isEqualTo(11);
        assertThat(first.scars()).containsExactly("Fire");

        Rival second = first.coming(LATER).out(BODY, 11, LATER).fought().struckDown(2, Map.of("Physical", 5.0), LATER);
        assertThat(second.escapes()).isEqualTo(2);
        assertThat(second.scars()).containsExactly("Fire", "Physical");

        Rival third = second.coming(LATER).out(BODY, 12, LATER).fought().struckDown(2, BURNT, LATER);
        assertThat(third.state()).isEqualTo(new State.Ended());
        assertThat(third.level()).as("the dead do not grow").isEqualTo(second.level());
        assertThat(third.scars()).hasSize(2);
    }

    @Test
    void aBlowItsPlayerHadNoPartInCostsNothing() {
        Rival back = out().struckDown(2, BURNT, LATER);

        assertThat(back.state()).isEqualTo(new State.Away());
        assertThat(back.escapes()).isZero();
        assertThat(back.scars()).isEmpty();
        assertThat(back.level()).isEqualTo(10);
    }

    @Test
    void aStrangerCannotFinishItEvenWithoutEscapesLeft() {
        assertThat(out().struckDown(0, BURNT, LATER).state()).isEqualTo(new State.Away());
        assertThat(out().fought().struckDown(0, BURNT, LATER).state()).isEqualTo(new State.Ended());
    }

    @Test
    void anEarlierFightDoesNotCountForTheNextVisit() {
        Rival next = out().fought().left(LATER).coming(LATER).out(BODY, 10, LATER);

        assertThat(next.state()).isEqualTo(new State.Out(BODY, false));
    }

    @Test
    void anEscapeWithoutAKnownWoundLeavesNoScar() {
        Rival back = out().fought().struckDown(2, Map.of(), LATER);

        assertThat(back.escapes()).isEqualTo(1);
        assertThat(back.scars()).isEmpty();
    }

    @Test
    void itReturnsNoWeakerThanItsPlayerAndAtMostFiveLevelsAbove() {
        assertThat(made(3).coming(LATER).out(BODY, 20, LATER).level()).isEqualTo(20);
        assertThat(made(22).coming(LATER).out(BODY, 20, LATER).level()).isEqualTo(22);
        assertThat(made(60).coming(LATER).out(BODY, 20, LATER).level()).isEqualTo(25);
    }

    @Test
    void anEndedRivalStaysEnded() {
        Rival ended = out().end();

        assertThat(ended.state()).isEqualTo(new State.Ended());
        assertThat(ended.coming(LATER)).isEqualTo(ended);
        assertThat(ended.left(LATER)).isEqualTo(ended);
        assertThat(ended.won(LATER)).isEqualTo(ended);
        assertThat(ended.struckDown(2, BURNT, LATER)).isEqualTo(ended);
    }

    @Test
    void theNewestScarWithATitleNamesIt() {
        Rival burnt = out().fought().struckDown(2, BURNT, LATER);
        Rival cut = burnt.coming(LATER).out(BODY, 11, LATER).fought().struckDown(2, Map.of("Physical", 5.0), LATER);
        Rival odd = burnt.coming(LATER).out(BODY, 11, LATER).fought().struckDown(2, Map.of("Unknown", 5.0), LATER);

        assertThat(KIND.fullName(made(10))).isEqualTo("Grak");
        assertThat(KIND.fullName(burnt)).isEqualTo("Grak the Burned");
        assertThat(KIND.fullName(cut)).isEqualTo("Grak the Cut");
        assertThat(KIND.fullName(odd)).as("a kind of damage without a title").isEqualTo("Grak the Burned");
    }

    @Test
    void theUsualKindsOfDamageHaveATitleWithoutAPack() {
        RivalKind plain = new RivalKind(0.25, 2, List.of("Grak"), Map.of(), Map.of(), List.of());

        assertThat(plain.fullName(out().fought().struckDown(2, Map.of("Ice", 5.0), LATER)))
                .isEqualTo("Grak the Frostbitten");
    }

    @Test
    void everyUsualKindOfDamageHasItsOwnTitle() {
        RivalKind plain = new RivalKind(0.25, 2, List.of("Grak"), Map.of(), Map.of(), List.of());

        Map.of(
                        "Physical", "Scarred",
                        "Slashing", "Cut",
                        "Bludgeoning", "Broken",
                        "Projectile", "Pierced",
                        "Fire", "Burned",
                        "Ice", "Frostbitten",
                        "Lightning", "Thunderstruck",
                        "Poison", "Poisoned")
                .forEach((damage, title) -> assertThat(
                                plain.fullName(out().fought().struckDown(2, Map.of(damage, 5.0), LATER)))
                        .isEqualTo("Grak the " + title));
    }

    @Test
    void whatCannotWorkIsRefused() {
        assertThatThrownBy(() -> made(0)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new RivalKind(1.1, 2, List.of("Grak"), Map.of(), Map.of(), List.of()))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new RivalKind(Double.NaN, 2, List.of("Grak"), Map.of(), Map.of(), List.of()))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new RivalKind(0.5, -1, List.of("Grak"), Map.of(), Map.of(), List.of()))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new RivalKind(0.5, 2, List.of(), Map.of(), Map.of(), List.of()))
                .isInstanceOf(DomainException.class);
    }
}
