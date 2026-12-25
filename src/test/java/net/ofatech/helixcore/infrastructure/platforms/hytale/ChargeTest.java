package net.ofatech.helixcore.infrastructure.platforms.hytale;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import org.junit.jupiter.api.Test;

class ChargeTest {

    private static final net.ofatech.controlcore.domain.model.PlayerId ANA =
            net.ofatech.controlcore.domain.model.PlayerId.of(java.util.UUID.randomUUID());
    private final List<String> logged = new ArrayList<>();
    private final Charge charge = new Charge(logged::add);

    // What each look at the player answers; null is "not there to be charged".
    private Boolean attempts(Boolean... answers) {
        Queue<Object> left = new ArrayDeque<>(Arrays.stream(answers)
                .map(answer -> answer == null ? (Object) "gone" : answer)
                .toList());
        return charge.take(ANA, () -> left.remove() instanceof Boolean answer ? answer : null);
    }

    @Test
    void aPlayerWhoChangedWorldIsFoundAgain() {
        assertThat(attempts(null, true)).isTrue();
        assertThat(logged).isEmpty();
    }

    @Test
    void anAnswerIsNotAskedTwice() {
        assertThat(attempts(false)).isFalse();
        assertThat(attempts(true)).isTrue();
    }

    @Test
    void aChargeThatCannotBeTakenIsRefusedAndLoggedOnce() {
        assertThat(attempts(null, null)).isFalse();
        assertThat(attempts(null, null)).isFalse();

        assertThat(logged).hasSize(1);

        charge.take(net.ofatech.controlcore.domain.model.PlayerId.of(java.util.UUID.randomUUID()), () -> null);
        assertThat(logged).as("another player").hasSize(2);
        assertThat(attempts(true)).isTrue();
        attempts(null, null);
        assertThat(logged).as("a new stall").hasSize(3);
    }

    @Test
    void onlyWhatIsThereIsTaken() {
        assertThat(Charge.covers(5, 5)).isTrue();
        assertThat(Charge.covers(4.5, 5)).isFalse();
        assertThat(Charge.covers(0, -3)).as("giving back").isTrue();
    }

    @Test
    void aPlayerWhoLeftIsForgotten() {
        attempts(null, null);
        charge.forget(ANA);
        attempts(null, null);

        assertThat(logged).hasSize(2);
    }
}
