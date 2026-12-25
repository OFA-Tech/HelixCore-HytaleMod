package net.ofatech.helixcore.domain.model.creature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Row;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Rules;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.View;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

class CreatureMemoryTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final UUID ANA = new UUID(0, 1);
    private static final UUID BO = new UUID(0, 2);
    private static final UUID CY = new UUID(0, 3);
    private static final Rules RULES = Rules.DEFAULT;
    private static final Offset<Double> CLOSE = within(1e-9);

    private static Rules rules(int players, boolean friendly) {
        return new Rules(players, friendly, RULES.regardHalf(), RULES.familiarityHalf(), -0.3, 0.5, RULES.learning());
    }

    private static Instant days(long days) {
        return NOW.plus(Duration.ofDays(days));
    }

    @Test
    void aStrangerIsUnknown() {
        assertThat(CreatureMemory.EMPTY.of(ANA, NOW, RULES)).isEqualTo(new Row(0, 0, NOW));
        assertThat(CreatureMemory.EMPTY.view(ANA, NOW, RULES)).isEqualTo(View.NONE);
    }

    @Test
    void changesAddUpAndStayInRange() {
        CreatureMemory memory =
                CreatureMemory.EMPTY.change(ANA, 0.1, -0.2, NOW, RULES).change(ANA, 0.1, -0.2, NOW, RULES);
        assertThat(memory.of(ANA, NOW, RULES).familiarity()).isEqualTo(0.2, CLOSE);
        assertThat(memory.of(ANA, NOW, RULES).regard()).isEqualTo(-0.4, CLOSE);

        Row most = memory.change(ANA, 5, -5, NOW, RULES).of(ANA, NOW, RULES);
        assertThat(most.familiarity()).isEqualTo(1);
        assertThat(most.regard()).isEqualTo(-1);
    }

    @Test
    void bothValuesFadeAtTheirOwnPace() {
        CreatureMemory memory = CreatureMemory.EMPTY.change(ANA, 0.8, -0.8, NOW, RULES);

        assertThat(memory.of(ANA, days(3), RULES).regard()).isEqualTo(-0.4, CLOSE);
        assertThat(memory.of(ANA, days(7), RULES).familiarity()).isEqualTo(0.4, CLOSE);
        assertThat(memory.of(ANA, days(6), RULES).regard()).isEqualTo(-0.2, CLOSE);
    }

    @Test
    void aChangeAddsToWhatIsLeftNotToWhatWas() {
        CreatureMemory memory =
                CreatureMemory.EMPTY.change(ANA, 0.8, -0.8, NOW, RULES).change(ANA, 0, -0.1, days(3), RULES);

        assertThat(memory.of(ANA, days(3), RULES).regard()).isEqualTo(-0.5, CLOSE);
    }

    @Test
    void aClockSetBackDoesNotMakeAMemoryStronger() {
        CreatureMemory memory = CreatureMemory.EMPTY.change(ANA, 0.5, -0.5, NOW, RULES);

        assertThat(memory.of(ANA, days(-30), RULES).regard()).isEqualTo(-0.5, CLOSE);
    }

    @Test
    void aGrudgeMakesItHostileUntilItFades() {
        CreatureMemory memory = CreatureMemory.EMPTY.change(ANA, 0.1, -0.5, NOW, RULES);

        assertThat(memory.view(ANA, NOW, RULES)).isEqualTo(View.HOSTILE);
        assertThat(memory.view(ANA, days(3), RULES)).isEqualTo(View.NONE);
        assertThat(CreatureMemory.EMPTY.change(BO, 0, -0.3, NOW, RULES).view(BO, NOW, RULES))
                .isEqualTo(View.HOSTILE);
    }

    @Test
    void itIsFriendlyOnlyWhenItsKindAllowsIt() {
        CreatureMemory memory = CreatureMemory.EMPTY.change(ANA, 0.1, 0.5, NOW, RULES);

        assertThat(memory.view(ANA, NOW, RULES)).isEqualTo(View.NONE);
        assertThat(memory.view(ANA, NOW, rules(16, true))).isEqualTo(View.FRIENDLY);
    }

    @Test
    void aFullMemoryForgetsTheLeastFamiliarOther() {
        Rules two = rules(2, false);
        CreatureMemory memory = CreatureMemory.EMPTY
                .change(ANA, 0.6, 0, NOW, two)
                .change(BO, 0.3, 0, NOW, two)
                .change(CY, 0.1, -0.5, NOW, two);

        assertThat(memory.rows())
                .as("the newcomer stays, or a full memory would never learn")
                .containsOnlyKeys(ANA, CY);
    }

    @Test
    void theLeastFamiliarIsJudgedAfterFading() {
        Rules two = rules(2, false);
        CreatureMemory memory = CreatureMemory.EMPTY
                .change(ANA, 0.6, 0, NOW, two)
                .change(BO, 0.3, 0, days(14), two)
                .change(CY, 0.1, 0, days(14), two);

        assertThat(memory.rows()).as("0.6 is 0.15 two weeks later").containsOnlyKeys(BO, CY);
    }

    @Test
    void smallStepsAddUp() {
        CreatureMemory memory = CreatureMemory.EMPTY;
        for (int minute = 0; minute < 10; minute++) {
            memory = memory.change(ANA, 0.02, 0, NOW.plusSeconds(60L * minute), RULES);
        }

        assertThat(memory.of(ANA, NOW.plusSeconds(540), RULES).familiarity()).isBetween(0.19, 0.2);
    }

    @Test
    void aFaintRowGoesAfterADayWithoutChange() {
        CreatureMemory memory =
                CreatureMemory.EMPTY.change(ANA, 0.04, -0.04, NOW, RULES).change(BO, 0.01, -0.9, NOW, RULES);

        assertThat(memory.pruned(NOW.plusSeconds(60), RULES).rows()).containsOnlyKeys(ANA, BO);
        assertThat(memory.pruned(days(1), RULES).rows()).containsOnlyKeys(BO);
        assertThat(memory.pruned(days(30), RULES).rows()).isEmpty();
    }

    @Test
    void rulesAndNumbersThatCannotWorkAreRefused() {
        assertThatThrownBy(() -> rules(0, false)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new Rules(1, false, Duration.ZERO, Duration.ofDays(1), -0.3, 0.5, RULES.learning()))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(
                        () -> new Rules(1, false, Duration.ofDays(1), Duration.ofDays(1), 0.1, 0.5, RULES.learning()))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new Row(Double.NaN, 0, NOW)).isInstanceOf(DomainException.class);
    }

    @Test
    void aMemorySaysNothingOfACreaturesOwnSummoner() {
        assertThat(CreatureMemory.toward(View.HOSTILE, "a", "a")).isEqualTo(View.NONE);
        assertThat(CreatureMemory.toward(View.HOSTILE, "a", "b")).isEqualTo(View.HOSTILE);
        assertThat(CreatureMemory.toward(View.FRIENDLY, null, null)).isEqualTo(View.FRIENDLY);
        assertThat(CreatureMemory.toward(View.HOSTILE, "a", null)).isEqualTo(View.HOSTILE);
    }
}
