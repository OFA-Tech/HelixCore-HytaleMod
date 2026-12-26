package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import net.ofatech.helixcore.domain.model.creature.Area;
import net.ofatech.helixcore.infrastructure.persistence.SavedJson;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The level range of a world: packs give one, an admin sets or removes one, and admin areas are kept. */
class AreaServiceTest {

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private AreaService area;

    @BeforeEach
    void start() {
        area = new AreaService(saves.file(folder.resolve("areas.json"), SavedJson.FORMAT), (message, error) -> {});
    }

    @Test
    void aWorldWithoutAnAreaIsEmpty() {
        assertThat(area.area("den")).isEmpty();
    }

    @Test
    void aPackAreaAppliesUntilAnAdminSetsOne() {
        area.packArea(new Area("den", 1, 20));
        assertThat(area.area("den")).hasValue(new Area("den", 1, 20));

        assertThat(area.setArea("den", 30, 40).isSuccess()).isTrue();
        assertThat(area.area("den")).hasValue(new Area("den", 30, 40));
    }

    @Test
    void removingAnAdminAreaBringsThePackAreaBack() {
        area.packArea(new Area("den", 1, 20));
        area.setArea("den", 30, 40);

        assertThat(area.removeArea("den").isSuccess()).isTrue();
        assertThat(area.area("den")).hasValue(new Area("den", 1, 20));
    }

    @Test
    void lowestBelowOneIsRefused() {
        assertThat(area.setArea("den", 0, 10).isSuccess()).isFalse();
        assertThat(area.area("den")).isEmpty();
    }

    @Test
    void lowestAboveHighestIsRefused() {
        assertThat(area.setArea("den", 10, 5).isSuccess()).isFalse();
        assertThat(area.area("den")).isEmpty();
    }

    @Test
    void anAdminAreaSurvivesANewServiceReadingTheSameFile() {
        area.setArea("den", 30, 40);
        AreaService again =
                new AreaService(saves.file(folder.resolve("areas.json"), SavedJson.FORMAT), (message, error) -> {});
        assertThat(again.area("den")).hasValue(new Area("den", 30, 40));
    }
}
