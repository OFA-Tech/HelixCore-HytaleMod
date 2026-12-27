package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
    private final List<String> warnings = new ArrayList<>();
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
    void damagedEntriesDoNotHideGoodAreas() {
        writeDamagedAreas();
        AreaService reopened = open();

        assertThat(reopened.area("den")).hasValue(new Area("den", 20, 30));
        assertThat(reopened.area("hill")).hasValue(new Area("hill", 1, 5));
        assertThat(reopened.area("reversed")).isEmpty();
        assertThat(warnings).hasSize(3);
    }

    @Test
    void savingAfterADamagedEntryKeepsAnOriginalCopy() throws Exception {
        writeDamagedAreas();
        Path file = folder.resolve("areas.json");
        String original = Files.readString(file);
        AreaService reopened = open();

        assertThat(reopened.removeArea("den").isSuccess()).isTrue();
        assertThat(folder.resolve("areas.json.broken")).hasContent(original);
        assertThat(open().area("hill")).hasValue(new Area("hill", 1, 5));
    }

    @Test
    void refusesToOverwriteDamagedAreasWhenTheyCannotBeCopied() throws Exception {
        writeDamagedAreas();
        Path file = folder.resolve("areas.json");
        String original = Files.readString(file);
        Files.createDirectory(folder.resolve("areas.json.broken"));
        AreaService reopened = open();

        assertThat(reopened.setArea("hill", 9, 9).isSuccess()).isFalse();
        assertThat(file).hasContent(original);
        assertThat(reopened.area("hill")).hasValue(new Area("hill", 1, 5));
    }

    private void writeDamagedAreas() {
        assertThat(saves.file(folder.resolve("areas.json"), SavedJson.FORMAT)
                        .write("""
                [
                  {"world":"den","lowest":20,"highest":30},
                  {"world":" ","lowest":1,"highest":5},
                  {"world":null,"lowest":1,"highest":5},
                  {"world":"reversed","lowest":5,"highest":1},
                  {"world":"hill","lowest":1,"highest":5}
                ]
                """)
                        .isSuccess())
                .isTrue();
    }

    @Test
    void settingAnAreaWithoutAWorldReturnsBadWorld() {
        AreasApi api = area;
        for (String world : java.util.Arrays.asList(null, "", " \t")) {
            assertThatCode(() ->
                            assertThat(api.setArea(world, 1, 10).error().code()).isEqualTo("Areas.BadWorld"))
                    .doesNotThrowAnyException();
        }
    }

    @Test
    void removingAnAreaWithoutAWorldReturnsBadWorld() {
        AreasApi api = area;
        for (String world : java.util.Arrays.asList(null, "", " \t")) {
            assertThatCode(() ->
                            assertThat(api.removeArea(world).error().code()).isEqualTo("Areas.BadWorld"))
                    .doesNotThrowAnyException();
        }
    }

    @Test
    void hunterCallsAlsoHandleMissingWorldsAndInvalidRoleLists() {
        AreasApi api = area;
        area.packArea(new Area("den", 1, 20, List.of("Wolf")));
        for (String world : java.util.Arrays.asList(null, "", " \t")) {
            assertThat(api.hunterRoles(world)).isEmpty();
            assertThat(api.setHunterRoles(world, List.of("Wolf")).error().code())
                    .isEqualTo("Areas.BadWorld");
        }
        assertThat(api.setHunterRoles("den", null).error().code()).isEqualTo("Areas.HunterRolesNotInPack");
        assertThat(api.setHunterRoles("den", java.util.Arrays.asList("Wolf", null))
                        .error()
                        .code())
                .isEqualTo("Areas.HunterRolesNotInPack");
    }

    @Test
    void areaCommandWarnsButSavesAnUnloadedWorld() {
        assertThat(area.setAreaMessage("den", 20, 30, "hill"::equals).fallbackText())
                .contains("No loaded world has that name");
        assertThat(open().area("den")).hasValue(new Area("den", 20, 30));
    }

    @Test
    void areaCommandDoesNotWarnAboutALoadedWorldOrOnRefusal() {
        var loaded = area.setAreaMessage("den", 20, 30, "den"::equals);
        assertThat(loaded.format(loaded.fallbackText())).isEqualTo("The level range of den is now 20 to 30.");
        assertThat(area.setAreaMessage("den", 0, 30, world -> {
                            throw new AssertionError(world);
                        })
                        .fallbackText())
                .isEqualTo("The lowest level must be 1 or more.");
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
                saves.file(folder.resolve("areas.json"), SavedJson.FORMAT),
                folder.resolve("areas.json"),
                (message, error) -> warnings.add(message),
                settings);
    }
}
