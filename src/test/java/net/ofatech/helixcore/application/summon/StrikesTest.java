package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.helixcore.application.summon.Strikes.Kill;
import org.junit.jupiter.api.Test;

class StrikesTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final UUID BO = new UUID(0, 2);

    @Test
    void aPlayerAnswersForTheirOwnHitAndAnOwnerForTheirCreatures() {
        assertThat(Strikes.answersFor(ANA, "body", body -> BO)).isEqualTo(ANA);
        assertThat(Strikes.answersFor(null, "body", body -> BO)).isEqualTo(BO);
        assertThat(Strikes.answersFor(null, (String) null, body -> BO)).isNull();
    }

    @Test
    void aHealOrACancelledHitIsNoHit() {
        assertThat(Strikes.counts(false, 1)).isTrue();
        assertThat(Strikes.counts(false, 0)).isFalse();
        assertThat(Strikes.counts(false, -1)).isFalse();
        assertThat(Strikes.counts(true, 1)).isFalse();
    }

    @Test
    void aKillIsAPlayersOrACreaturesKillOfAPlayerOrNeither() {
        assertThat(Strikes.kill(true, true, false, false)).isEqualTo(Kill.BY_A_PLAYER);
        assertThat(Strikes.kill(true, true, false, true)).isEqualTo(Kill.BY_A_PLAYER);
        assertThat(Strikes.kill(true, true, true, true)).isEqualTo(Kill.OTHER);
        assertThat(Strikes.kill(true, false, false, true)).isEqualTo(Kill.OF_A_PLAYER_BY_A_CREATURE);
        assertThat(Strikes.kill(true, false, false, false)).isEqualTo(Kill.OTHER);
        assertThat(Strikes.kill(false, false, false, true)).isEqualTo(Kill.OTHER);
    }

    @Test
    void aStepThatFailsOnceIsReportedOnceAndNotRunAgain() {
        List<String> problems = new ArrayList<>();
        List<String> ran = new ArrayList<>();
        Strikes strikes = new Strikes((problem, cause) -> problems.add(problem));

        strikes.steering(() -> ran.add("first"));
        strikes.steering(() -> {
            throw new IllegalStateException("no");
        });
        strikes.steering(() -> ran.add("after"));

        assertThat(ran).containsExactly("first");
        assertThat(problems).containsExactly("Summons will not be pointed at targets: the game refused it");
    }
}
