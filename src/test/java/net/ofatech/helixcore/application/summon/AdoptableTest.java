package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.controlcore.domain.result.Error;
import org.junit.jupiter.api.Test;

/** What the game's adapter refuses before a creature can be adopted. */
class AdoptableTest {

    @org.junit.jupiter.api.Test
    void aRevivedCreatureDropsNothingAlsoOnceItWasSetFree() {
        org.assertj.core.api.Assertions.assertThat(Adoptable.dropsNothing(false, false))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(Adoptable.dropsNothing(true, false))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(Adoptable.dropsNothing(false, true))
                .isTrue();
    }

    private static String code(String role, boolean dead, boolean summon, boolean inEncounter) {
        return Adoptable.refusal(role, dead, summon, inEncounter)
                .map(Error::code)
                .orElse("");
    }

    @Test
    void aBodyWithNoCreatureRoleIsNotThereAndSoIsAPlayer() {
        assertThat(code(null, false, false, false)).isEqualTo("Individual.NotThere");
    }

    @Test
    void aDeadBodyIsNotThere() {
        assertThat(code("Deer", true, false, false)).isEqualTo("Individual.NotThere");
    }

    @Test
    void aSummonCannotBeAdopted() {
        assertThat(code("Deer", false, true, false)).isEqualTo("Individual.Taken");
    }

    @Test
    void aCreatureOfARunningEncounterCannotBeAdopted() {
        assertThat(code("Deer", false, false, true)).isEqualTo("Individual.InEncounter");
    }

    @Test
    void aKindThatLeavesOnItsOwnCannotBeAdopted() {
        for (String role : java.util.List.of("Wolf_Trork_Hunter", "Spider_Cave_Spiderling", "Risen_Knight")) {
            assertThat(code(role, false, false, false)).as(role).isEqualTo("Individual.Leaves");
        }
        assertThat(code("Spider_Cave", false, false, false)).isEmpty();
    }

    @Test
    void anyOtherLivingCreatureCanBe() {
        assertThat(code("Deer", false, false, false)).isEmpty();
    }

    @org.junit.jupiter.api.Test
    void aBodyIsNewMovedOrReadFromDisk() {
        Object mark = new Object();
        org.assertj.core.api.Assertions.assertThat(Adoptable.arrival(null, mark, true))
                .isEqualTo(Adoptable.Arrival.LOADED);
        org.assertj.core.api.Assertions.assertThat(Adoptable.arrival(mark, mark, false))
                .isEqualTo(Adoptable.Arrival.MOVED);
        org.assertj.core.api.Assertions.assertThat(Adoptable.arrival(new Object(), mark, false))
                .isEqualTo(Adoptable.Arrival.NEW);
        org.assertj.core.api.Assertions.assertThat(Adoptable.arrival(null, null, false))
                .isEqualTo(Adoptable.Arrival.NEW);
    }

    @Test
    void aCreatureSomebodyRidesIsStillTheCreatureItWas() {
        assertThat(Adoptable.role("Empty_Role", "Horse")).isEqualTo("Horse");
        // Hytale leaves what it kept on a creature for a moment after the dismount.
        assertThat(Adoptable.role("Tamed_Horse", "Horse")).isEqualTo("Tamed_Horse");
        assertThat(Adoptable.role("Empty_Role", null)).isEqualTo("Empty_Role");
        assertThat(Adoptable.role("Deer", null)).isEqualTo("Deer");
    }

    @org.junit.jupiter.api.Test
    void onlyOurOwnLineageIsOursToTakeAway() {
        org.assertj.core.api.Assertions.assertThat(Adoptable.ourLineage("helixcore:abc"))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(Adoptable.ourLineage("encounter:abc"))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(Adoptable.ourLineage(null)).isFalse();
    }
}
