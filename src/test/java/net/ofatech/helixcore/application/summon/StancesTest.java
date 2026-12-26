package net.ofatech.helixcore.application.summon;

import static net.ofatech.helixcore.domain.model.summon.Summon.Stance.FOLLOW;
import static net.ofatech.helixcore.domain.model.summon.Summon.Stance.NONE;
import static net.ofatech.helixcore.domain.model.summon.Summon.Stance.PROTECT;
import static net.ofatech.helixcore.domain.model.summon.Summon.Stance.STAY;
import static net.ofatech.helixcore.domain.model.summon.Summon.Stance.WANDER;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.summon.Stances.Move;
import net.ofatech.helixcore.application.summon.Stances.Point;
import org.junit.jupiter.api.Test;

class StancesTest {

    private final Stances stances = new Stances();
    private final UUID wolf = UUID.randomUUID();
    private final PlayerId ana = PlayerId.of(UUID.randomUUID());
    private final Point spot = new Point(0, 0, 0);

    private Move step(double x, Point owner) {
        return stances.step(wolf, "home", new Point(x, 0, 0), owner);
    }

    @Test
    void anOrderThatEndsGivesTheCreatureItsOldLeashBack() {
        Point old = new Point(7, 8, 9);
        stances.set(wolf, ana, STAY);
        stances.keep(wolf, "home", old);
        stances.set(wolf, ana, FOLLOW);
        stances.keep(wolf, "home", spot);
        assertThat(stances.ended()).as("still under an order").isEmpty();
        assertThat(stances.giveBack(wolf, "home")).isEmpty();

        stances.end(wolf);

        assertThat(stances.of(wolf)).isEqualTo(NONE);
        assertThat(stances.ended()).containsExactly(wolf);
        assertThat(stances.giveBack(wolf, "home")).contains(old);
        assertThat(stances.ended()).isEmpty();
    }

    @Test
    void anOrderTakenBackGivesTheLeashBackToo() {
        stances.set(wolf, ana, STAY);
        stances.keep(wolf, "home", spot);

        stances.set(wolf, ana, NONE);

        assertThat(stances.giveBack(wolf, "home")).contains(spot);
    }

    @Test
    void aLeashOfAnotherWorldOrOfABodyThatIsGoneIsDropped() {
        stances.set(wolf, ana, STAY);
        stances.keep(wolf, "home", spot);
        stances.end(wolf);
        assertThat(stances.giveBack(wolf, "cave")).isEmpty();
        assertThat(stances.ended()).isEmpty();

        stances.set(wolf, ana, STAY);
        stances.keep(wolf, "home", spot);
        stances.gone(wolf);
        assertThat(stances.ordered()).isEmpty();
        assertThat(stances.ended()).isEmpty();
    }

    @Test
    void anOrderIsKeptUntilItIsTakenBack() {
        stances.set(wolf, ana, STAY);

        assertThat(stances.of(wolf)).isEqualTo(STAY);
        assertThat(stances.ordered()).containsExactly(new Stances.Ordered(wolf, ana, STAY));

        stances.set(wolf, ana, NONE);
        assertThat(stances.of(wolf)).isEqualTo(NONE);
        assertThat(stances.ordered()).isEmpty();
        assertThat(step(50, spot)).isEqualTo(new Move(null, null));
    }

    @Test
    void aFollowerIsDrawnToItsOwnerAndBroughtWhenLeftFarBehind() {
        for (var order : new net.ofatech.helixcore.domain.model.summon.Summon.Stance[] {FOLLOW, PROTECT}) {
            stances.set(wolf, ana, order);

            assertThat(step(12, spot)).isEqualTo(new Move(spot, null));
            assertThat(step(13, spot)).isEqualTo(new Move(spot, spot));
            assertThat(step(13, null)).isEqualTo(new Move(null, null));
        }
    }

    @Test
    void aStayingOneIsHeldWhereItFirstWas() {
        stances.set(wolf, ana, STAY);
        Point first = new Point(5, 0, 0);

        assertThat(step(5, new Point(99, 0, 0))).isEqualTo(new Move(first, null));
        assertThat(step(7, null)).isEqualTo(new Move(first, null));
        assertThat(step(8, null)).isEqualTo(new Move(first, first));

        Point there = new Point(40, 0, 0);
        assertThat(stances.step(wolf, "away", there, null))
                .as("another world has other places")
                .isEqualTo(new Move(there, null));
    }

    @Test
    void aWanderingOneRoamsAboutThatSpotAndIsNeverMoved() {
        stances.set(wolf, ana, WANDER);
        step(5, spot);

        assertThat(step(60, spot)).isEqualTo(new Move(new Point(5, 0, 0), null));
    }

    @Test
    void anOrderGivenAgainTakesANewSpot() {
        stances.set(wolf, ana, STAY);
        step(5, null);
        stances.set(wolf, ana, STAY);

        assertThat(step(30, null)).isEqualTo(new Move(new Point(30, 0, 0), null));
    }

    @Test
    void onlyAFollowerJoinsItsOwnersFightsAndAGuardOnlyDefends() {
        assertThat(stances.joins(wolf)).isTrue();
        assertThat(stances.defends(wolf)).isTrue();
        for (var order : new net.ofatech.helixcore.domain.model.summon.Summon.Stance[] {STAY, WANDER}) {
            stances.set(wolf, ana, order);
            assertThat(stances.joins(wolf)).isFalse();
            assertThat(stances.defends(wolf)).isFalse();
        }
        stances.set(wolf, ana, FOLLOW);
        assertThat(stances.joins(wolf)).isTrue();
        assertThat(stances.defends(wolf)).isTrue();
        stances.set(wolf, ana, PROTECT);
        assertThat(stances.joins(wolf)).isFalse();
        assertThat(stances.defends(wolf)).isTrue();
    }

    @Test
    void aButtonStepsThroughTheOrdersACreatureCanTake() {
        assertThat(Stances.next(NONE, false)).isEqualTo(FOLLOW);
        assertThat(Stances.next(WANDER, false)).isEqualTo(PROTECT);
        assertThat(Stances.next(PROTECT, false)).isEqualTo(NONE);
        assertThat(Stances.next(WANDER, true)).isEqualTo(NONE);
    }

    @Test
    void beingBroughtBackEndsStayingAndWanderingOnly() {
        for (var order : new net.ofatech.helixcore.domain.model.summon.Summon.Stance[] {STAY, WANDER}) {
            stances.set(wolf, ana, order);
            stances.recalled(wolf);
            assertThat(stances.of(wolf)).isEqualTo(NONE);
        }
        for (var order : new net.ofatech.helixcore.domain.model.summon.Summon.Stance[] {FOLLOW, PROTECT}) {
            stances.set(wolf, ana, order);
            stances.recalled(wolf);
            assertThat(stances.of(wolf)).isEqualTo(order);
        }
    }
}
