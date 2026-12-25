package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Whom a player's summons are aimed at. */
class AssistingTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final UUID MATE = new UUID(0, 2);
    private static final UUID ENEMY = new UUID(0, 3);
    private static final UUID QUIET = new UUID(0, 4);

    private final Assisting assisting = new Assisting(
            Set.of(QUIET)::contains, (owner, other) -> Set.of(owner, other).equals(Set.of(ANA, MATE)));

    @Test
    void theyFollowTheirOwnersHitButNotOnSomeoneTheOwnerMayNotHarm() {
        assertThat(assisting.follows(ANA, null)).isTrue();
        assertThat(assisting.follows(ANA, ENEMY)).isTrue();
        assertThat(assisting.follows(ANA, MATE)).isFalse();
        assertThat(assisting.follows(QUIET, ENEMY)).isFalse();
        assertThat(assisting.follows(null, ENEMY)).isFalse();
    }

    @Test
    void theyDefendTheirOwnerButNotAgainstSomeoneTheOwnerMayNotHarm() {
        assertThat(assisting.defends(ANA, null, null)).isTrue();
        assertThat(assisting.defends(ANA, ENEMY, null)).isTrue();
        assertThat(assisting.defends(ANA, null, MATE)).isTrue();
        assertThat(assisting.defends(ANA, MATE, null)).isFalse();
        assertThat(assisting.defends(ANA, null, ANA)).isFalse();
        assertThat(assisting.defends(QUIET, ENEMY, null)).isFalse();
        assertThat(assisting.defends(null, ENEMY, null)).isFalse();
    }
}
