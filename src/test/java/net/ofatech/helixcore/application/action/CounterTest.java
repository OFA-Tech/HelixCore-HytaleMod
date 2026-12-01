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

    @Test
    void marksOfDifferentOwnersMeetingOnATargetReactOnceAndAreSpent() {
        Marks<String> marks = new Marks<>();
        var freeze = new net.ofatech.helixcore.domain.model.action.Reaction(
                "freeze", java.util.List.of("wet", "cold"), 6, java.util.Optional.empty(), java.util.List.of());
        var all = java.util.List.of(freeze);

        marks.add("ana", "wet", "wolf", 1, 3, 0, 10_000);
        assertThat(marks.react(all, "wolf", 1)).as("only one of the two").isEmpty();
        marks.add("bo", "cold", "wolf", 1, 3, 0, 10_000);
        assertThat(marks.react(all, "wolf", 1)).contains(freeze);
        assertThat(marks.react(all, "wolf", 1)).as("spent").isEmpty();

        marks.add("ana", "wet", "bear", 1, 3, 0, 1_000);
        marks.add("bo", "cold", "bear", 1, 3, 5_000, 10_000);
        assertThat(marks.react(all, "bear", 5_000)).as("the wet had dried").isEmpty();
    }
}
