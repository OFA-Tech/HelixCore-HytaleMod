package net.ofatech.helixcore.domain.model.combo;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ComboMatcherTest {

    private static final Instant START = Instant.parse("2026-11-28T12:00:00Z");
    private static final Duration GAP = Duration.ofMillis(600);

    private static final Combo JAB_JAB =
            new Combo("demo:double-jab", List.of(ComboStep.of("jab", GAP), ComboStep.of("jab", GAP)), "demo:flurry");
    private static final Combo JAB_JAB_KICK = new Combo(
            "demo:finisher",
            List.of(
                    ComboStep.of("jab", GAP),
                    ComboStep.of("jab", GAP),
                    ComboStep.of("kick", GAP).perfectBetween(Duration.ofMillis(300), Duration.ofMillis(400))),
            "demo:uppercut");
    private static final List<Combo> COMBOS = List.of(JAB_JAB, JAB_JAB_KICK);

    private List<InputRecord> buffer = List.of();
    private Instant now = START;

    private Optional<ComboMatch> press(String input, long millisLater) {
        now = now.plusMillis(millisLater);
        buffer = ComboMatcher.remember(buffer, new InputRecord(input, now), 8);
        return ComboMatcher.match(buffer, COMBOS);
    }

    @Test
    void aSequencePressedInTimeCompletesWhenItsLastStepLands() {
        assertThat(press("jab", 0)).isEmpty();

        Optional<ComboMatch> match = press("jab", 500);

        assertThat(match).map(ComboMatch::combo).contains(JAB_JAB);
    }

    @Test
    void aStepThatComesTooLateBreaksTheChain() {
        press("jab", 0);

        assertThat(press("jab", 601)).isEmpty();
    }

    @Test
    void theLongestCompletedComboWins() {
        press("jab", 0);
        press("jab", 200);

        Optional<ComboMatch> match = press("kick", 200);

        assertThat(match).map(ComboMatch::combo).contains(JAB_JAB_KICK);
    }

    @Test
    void aTimedStepIsPerfectOnlyInsideItsWindow() {
        press("jab", 0);
        press("jab", 200);
        Optional<ComboMatch> early = press("kick", 299);

        buffer = List.of();
        press("jab", 1000);
        press("jab", 200);
        Optional<ComboMatch> onTime = press("kick", 350);

        assertThat(early).map(ComboMatch::perfect).contains(false);
        assertThat(onTime).map(ComboMatch::perfect).contains(true);
    }

    @Test
    void aComboWithoutTimedStepsIsNeverPerfect() {
        press("jab", 0);

        assertThat(press("jab", 100)).map(ComboMatch::perfect).contains(false);
    }

    @Test
    void anotherInputInBetweenBreaksTheChain() {
        press("jab", 0);
        press("block", 100);

        assertThat(press("jab", 100)).isEmpty();
    }

    @Test
    void theBufferKeepsOnlyTheNewestInputs() {
        List<InputRecord> records = new ArrayList<>();
        for (int press = 0; press < 5; press++) {
            records = ComboMatcher.remember(records, new InputRecord("jab", START.plusSeconds(press)), 3);
        }

        assertThat(records)
                .extracting(InputRecord::at)
                .containsExactly(START.plusSeconds(2), START.plusSeconds(3), START.plusSeconds(4));
    }
}
