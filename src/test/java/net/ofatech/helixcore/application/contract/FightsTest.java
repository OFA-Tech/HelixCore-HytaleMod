package net.ofatech.helixcore.application.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class FightsTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final UUID BO = new UUID(0, 2);

    private final Fights fights = new Fights();

    @Test
    void whoStrikesFirstStartsIt() {
        fights.struck(BO, ANA, 100);
        fights.struck(ANA, BO, 101);

        assertThat(fights.startedBy(ANA, BO, 101)).contains(BO);
        assertThat(fights.startedBy(BO, ANA, 101)).contains(BO);
    }

    @Test
    void everyHitKeepsItGoing() {
        fights.struck(BO, ANA, 100);
        fights.struck(ANA, BO, 129);
        fights.struck(ANA, BO, 158);

        assertThat(fights.startedBy(ANA, BO, 187)).contains(BO);
    }

    @Test
    void afterThirtyQuietSecondsANewOneStarts() {
        fights.struck(BO, ANA, 100);
        assertThat(fights.startedBy(ANA, BO, 130)).isEmpty();

        fights.struck(ANA, BO, 131);

        assertThat(fights.startedBy(ANA, BO, 131)).contains(ANA);
    }

    @Test
    void tidyingKeepsWhatStillGoesOn() {
        fights.struck(BO, ANA, 100);

        fights.tidy(129);

        assertThat(fights.startedBy(ANA, BO, 129)).contains(BO);
    }
}
