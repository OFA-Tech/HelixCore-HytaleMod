package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.controlcore.domain.result.Error;
import org.junit.jupiter.api.Test;

/** What the game's adapter refuses before a creature can be adopted. */
class AdoptableTest {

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
    void anyOtherLivingCreatureCanBe() {
        assertThat(code("Deer", false, false, false)).isEmpty();
    }
}
