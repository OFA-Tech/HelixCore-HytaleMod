package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CommandTextTest {

    @Test
    void theQuotesAroundANameWithSpacesAreNotPartOfIt() {
        assertThat(CommandText.unquoted("\"Old Rex\"")).isEqualTo("Old Rex");
        assertThat(CommandText.unquoted("'Old Rex'")).isEqualTo("Old Rex");
        assertThat(CommandText.unquoted("d'Agua")).isEqualTo("d'Agua");
        assertThat(CommandText.unquoted("\"")).isEqualTo("\"");
    }
}
