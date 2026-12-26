package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.helixcore.domain.model.creature.CreatureMemory.View;
import org.junit.jupiter.api.Test;

class AttitudeRulesTest {

    @Test
    void aGrudgeSpeaksAfterScriptedOverridesAndBeforeLineageReputationAndSpecies() {
        // The game asks in rising order: overrides at 0, spawn lineage and reputation at 100, species at 200.
        assertThat(AttitudeRules.priority(0)).isEqualTo(50);
        assertThat(AttitudeRules.priority(10)).isEqualTo(60);
    }

    @Test
    void onlyAViewThatSaysSomethingDecidesTheAttitude() {
        assertThat(AttitudeRules.attitude(View.HOSTILE, "hostile", "friendly")).isEqualTo("hostile");
        assertThat(AttitudeRules.attitude(View.FRIENDLY, "hostile", "friendly")).isEqualTo("friendly");
        assertThat(AttitudeRules.attitude(View.NONE, "hostile", "friendly")).isNull();
    }
}
