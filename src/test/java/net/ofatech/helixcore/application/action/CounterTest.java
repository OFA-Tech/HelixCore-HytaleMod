package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.helixcore.domain.model.action.Marks;
import org.junit.jupiter.api.Test;

/** Taking marks off a target, whoever placed them. */
class CounterTest {

    @Test
    void clearingATargetTakesEveryOwnersMarksOffItAndLeavesOtherTargetsAlone() {
        Marks<String> marks = new Marks<>();
        marks.add("ana", "thunder", "wolf", 2, 5, 0, 10_000);
        marks.add("bo", "frost", "wolf", 1, 5, 0, 10_000);
        marks.add("ana", "thunder", "bear", 3, 5, 0, 10_000);

        assertThat(marks.clear("wolf")).isEqualTo(3);
        assertThat(marks.count("ana", "thunder", "wolf", 1)).isZero();
        assertThat(marks.count("bo", "frost", "wolf", 1)).isZero();
        assertThat(marks.count("ana", "thunder", "bear", 1)).isEqualTo(3);
    }
}
