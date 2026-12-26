package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.AreasApi;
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
        area = open();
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
        AreaService again = open();
        assertThat(again.area("den")).hasValue(new Area("den", 30, 40));
    }

    @Test
    void adminRangeDoesNotReplaceThePacksHunterList() {
        area.packArea(new Area("den", 1, 20, List.of("Wolf")));
        area.setArea("den", 30, 40);

        assertThat(area.hunterRoles("den")).containsExactly("Wolf");
    }

    @Test
    void anotherModCanNarrowTheListButCannotOptInOrIntroduceARole() {
        area.packArea(new Area("den", 1, 20, List.of("Wolf", "Bear")));
        area.setArea("adminOnly", 1, 20);

        assertThat(area.setHunterRoles("adminOnly", List.of("Wolf")).isSuccess())
                .isFalse();
        assertThat(area.setHunterRoles("den", List.of("Spider")).isSuccess()).isFalse();
        assertThat(area.setHunterRoles("den", List.of("Bear")).isSuccess()).isTrue();
        assertThat(area.hunterRoles("den")).containsExactly("Bear");
        assertThat(area.setHunterRoles("den", List.of()).isSuccess()).isTrue();
        assertThat(area.hunterRoles("den")).isEmpty();
    }

    @Test
    void hunterSettingsAreWritableAndStartAtTenLevelsAndThirtyMinutes() {
        AreasApi api = area;
        assertThat(api.hunterLevelMargin().get()).isEqualTo(10);
        assertThat(api.hunterCooldownMinutes().get()).isEqualTo(30);
        assertThat(api.hunterLevelMargin().set(12).isSuccess()).isTrue();
        assertThat(api.hunterCooldownMinutes().set(45).isSuccess()).isTrue();
        assertThat(api.hunterLevelMargin().get()).isEqualTo(12);
        assertThat(api.hunterCooldownMinutes().get()).isEqualTo(45);
    }

    private AreaService open() {
        SettingsApi settings = SettingsApi.class.cast(Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {SettingsApi.class}, (proxy, method, args) -> {
                    var definition = (SettingDefinition<?>) args[0];
                    var value = new AtomicReference<>(definition.defaultValue().toString());
                    return Result.success(Proxy.newProxyInstance(
                            getClass().getClassLoader(),
                            new Class<?>[] {Setting.class},
                            (handle, call, arguments) -> switch (call.getName()) {
                                case "get" -> Integer.valueOf(value.get());
                                case "set" -> {
                                    value.set(arguments[0].toString());
                                    yield Result.success(null);
                                }
                                default -> throw new UnsupportedOperationException(call.getName());
                            }));
                }));
        return new AreaService(
                saves.file(folder.resolve("areas.json"), SavedJson.FORMAT), (message, error) -> {}, settings);
    }
}
