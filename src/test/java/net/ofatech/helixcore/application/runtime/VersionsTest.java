package net.ofatech.helixcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VersionsTest {

    @Test
    void comparesEachNumberNotTheText() {
        assertThat(Versions.atLeast("2.6.0", "2.6.0")).isTrue();
        assertThat(Versions.atLeast("2.10.0", "2.6.0")).isTrue();
        assertThat(Versions.atLeast("3.0.0", "2.6.0")).isTrue();
        assertThat(Versions.atLeast("2.6", "2.6.0")).isTrue();
        assertThat(Versions.atLeast("2.5.9", "2.6.0")).isFalse();
        assertThat(Versions.atLeast("1.99.99", "2.6.0")).isFalse();
    }

    @Test
    void aVersionThatCannotBeReadIsTooOld() {
        assertThat(Versions.atLeast("", "2.6.0")).isFalse();
        assertThat(Versions.atLeast("two", "2.6.0")).isFalse();
        assertThat(Versions.atLeast(null, "2.6.0")).isFalse();
    }
}
