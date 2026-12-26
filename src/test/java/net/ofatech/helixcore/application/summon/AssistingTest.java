package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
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
    void theAttackersSummonsGoForTheOneHitAndTheHurtPlayersForTheAttacker() {
        List<String> aimed = new ArrayList<>();
        Function<UUID, List<String>> summons = owner -> List.of(owner.equals(ANA) ? "anas" : "enemys");

        assisting.steer(
                ANA, ENEMY, null, "ana", "enemy", summons, summons, (summon, at) -> aimed.add(summon + ">" + at));
        assertThat(aimed).containsExactly("anas>enemy", "enemys>ana");

        aimed.clear();
        // Ana's own summon hit her: hers do not turn on it.
        assisting.steer(null, ANA, ANA, "pet", "ana", summons, summons, (summon, at) -> aimed.add(summon + ">" + at));
        assertThat(aimed).isEmpty();

        assisting.steer(null, ANA, ENEMY, "pet", "ana", summons, summons, (summon, at) -> aimed.add(summon + ">" + at));
        assertThat(aimed).containsExactly("anas>pet");
    }

    @Test
    void theyFollowTheirOwnersHitButNotOnSomeoneTheOwnerMayNotHarm() {
        assertThat(assisting.follows(ANA, null)).isTrue();
        assertThat(assisting.follows(ANA, ENEMY)).isTrue();
        assertThat(assisting.follows(ANA, MATE)).isFalse();
        assertThat(assisting.follows(QUIET, ENEMY)).isFalse();
        assertThat(assisting.follows(null, ENEMY)).isFalse();
    }

    @Test
    void aGuardGoesAfterWhoeverHitsItsOwnerButNotAfterWhatTheOwnerHits() {
        var aimed = new java.util.ArrayList<String>();
        Assisting assisting = new Assisting(one -> false, (one, other) -> false);

        assisting.steer(
                ANA,
                ENEMY,
                null,
                "ana",
                "enemy",
                owner -> java.util.List.of(owner.equals(ANA) ? "ana-joins" : "enemy-joins"),
                owner -> java.util.List.of(owner.equals(ANA) ? "ana-guards" : "enemy-guards"),
                (summon, target) -> aimed.add(summon + ">" + target));

        assertThat(aimed).containsExactly("ana-joins>enemy", "enemy-guards>ana");
    }

    @Test
    void theyDefendTheirOwnerButNotAgainstSomeoneTheOwnerMayNotHarm() {
        assertThat(assisting.defends(ANA, null, null)).isTrue();
        assertThat(assisting.defends(ANA, ENEMY, null)).isTrue();
        assertThat(assisting.defends(ANA, null, ENEMY)).isTrue();
        assertThat(assisting.defends(ANA, null, MATE)).isFalse();
        assertThat(assisting.defends(ANA, MATE, null)).isFalse();
        assertThat(assisting.defends(ANA, null, ANA)).isFalse();
        assertThat(assisting.defends(QUIET, ENEMY, null)).isFalse();
        assertThat(assisting.defends(null, ENEMY, null)).isFalse();
    }
}
