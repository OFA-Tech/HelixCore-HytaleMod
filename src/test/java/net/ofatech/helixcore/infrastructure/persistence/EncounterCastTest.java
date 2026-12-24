package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EncounterCastTest {

    @Test
    void aRoleIsFoundWhereverTheFileNamesIt() {
        assertThat(EncounterCast.named("""
                {"Parameters": {"Boss": {"Value": "My_Dragon"}},
                 "Instructions": [{"Actions": [{"Type": "Spawn", "Kind": "My_Guard", "Count": [1, 2]}]}]}""")).contains("My_Dragon", "My_Guard").doesNotContain("Kind", "1");
    }
}
