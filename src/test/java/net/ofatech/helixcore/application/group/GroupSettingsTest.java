package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.rival.RivalSettings;
import net.ofatech.helixcore.domain.model.group.Group;
import org.junit.jupiter.api.Test;

class GroupSettingsTest {

    private final Map<String, Object> values = new HashMap<>();
    private final Map<String, Consumer<?>> listeners = new HashMap<>();
    private final List<String> changes = new ArrayList<>();

    private final GroupSettings limits = new GroupSettings(settings(), () -> changes.add("bonus"));

    private SettingsApi settings() {
        return proxy(SettingsApi.class, (method, args) -> {
            SettingDefinition<?> definition = (SettingDefinition<?>) args[0];
            String id = definition.id().toString();
            values.putIfAbsent(id, definition.defaultValue());
            return Result.success(proxy(Setting.class, (called, with) -> {
                if (called.equals("onChange")) {
                    listeners.put(id, (Consumer<?>) with[0]);
                    return null;
                }
                return values.get(id);
            }));
        });
    }

    private interface Call {
        Object with(String method, Object[] args);
    }

    private <T> T proxy(Class<T> type, Call call) {
        return type.cast(Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {type},
                (proxy, method, args) -> call.with(method.getName(), args)));
    }

    @Test
    void everyTypeHasItsOwnLimit() {
        Group.Type guild = new Group.Type("MyMod:guild", "Guild", 0, List.of("master"), false, true, 0, 3);
        limits.added(guild);

        assertThat(values)
                .containsEntry("helixcore:groups-per-player", 5)
                .containsEntry("helixcore:other-group-bonus", 0)
                .containsEntry("helixcore:group-limit-mymod-guild", 3);
        values.put("helixcore:group-limit-mymod-guild", 1);
        assertThat(limits.perType(guild)).isEqualTo(1);
        values.put("helixcore:groups-per-player", 7);
        values.put("helixcore:other-group-bonus", 25);
        assertThat(limits.perPlayer()).isEqualTo(7);
        assertThat(limits.otherBonusPercent()).isEqualTo(25);
        assertThat(limits.perType(Group.Type.PARTY))
                .as("one with no setting keeps its own")
                .isEqualTo(1);
    }

    @Test
    void onlyTheBonusAsksForNewBonuses() {
        assertThat(listeners).containsOnlyKeys("helixcore:other-group-bonus");
        listeners.get("helixcore:other-group-bonus").accept(null);
        assertThat(changes).containsExactly("bonus");
    }

    @Test
    void rivalsAreOffUntilAnAdminSwitchesThemOn() {
        RivalSettings rivals = new RivalSettings(settings());

        assertThat(rivals.getAsBoolean()).isFalse();
        values.put("helixcore:rivals", true);
        assertThat(rivals.getAsBoolean()).isTrue();
    }

    @Test
    void howManyCreaturesAreKeptAreSettings() {
        var creatures = new net.ofatech.helixcore.application.summon.SummonSettings(settings());

        assertThat(values)
                .containsEntry("helixcore:creatures_per_player", 30)
                .containsEntry("helixcore:creatures_per_group", 200)
                .containsEntry("helixcore:creatures_per_server", 5000);
        values.put("helixcore:creatures_per_player", 1);
        values.put("helixcore:creatures_per_group", 2);
        values.put("helixcore:creatures_per_server", 3);
        assertThat(List.of(creatures.perPlayer(), creatures.perGroup(), creatures.perServer()))
                .containsExactly(1, 2, 3);
    }

    @Test
    void reviveSettingsHaveDefaultsAndNothingToPayMakesItFree() {
        var creatures = new net.ofatech.helixcore.application.summon.SummonSettings(settings());

        assertThat(values)
                .containsEntry("helixcore:creature_revive_minutes", 10)
                .containsEntry("helixcore:creature_revive_item", "Ingredient_Life_Essence")
                .containsEntry("helixcore:creature_revive_count", 20);
        assertThat(creatures.reviveWait()).isEqualTo(java.time.Duration.ofMinutes(10));
        assertThat(creatures.reviveCost())
                .contains(new net.ofatech.helixcore.domain.model.ability.ItemCost("Ingredient_Life_Essence", 20));

        values.put("helixcore:creature_revive_minutes", 3);
        assertThat(creatures.reviveWait()).isEqualTo(java.time.Duration.ofMinutes(3));
        values.put("helixcore:creature_revive_item", "  ");
        assertThat(creatures.reviveCost()).as("no item").isEmpty();
        values.put("helixcore:creature_revive_item", "Ore_Gold");
        values.put("helixcore:creature_revive_count", 0);
        org.assertj.core.api.Assertions.assertThatCode(() -> assertThat(creatures.reviveCost())
                        .as("a count of nothing")
                        .isEmpty())
                .doesNotThrowAnyException();
    }

    @Test
    void theControlCoreAskedForIsTheOneBuiltAgainst() throws java.io.IOException {
        var built = new java.util.Properties();
        try (var in = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("gradle.properties"))) {
            built.load(in);
        }
        String version = built.getProperty("controlcore_version");

        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/manifest.json")))
                .contains("\"OFATech:ControlCore\": \">=" + version + "\"");
        assertThat(built.getProperty("manifest_dependencies")).contains("OFATech:ControlCore=>=" + version);
    }

    @Test
    void theRulesOfWarAreSettings() {
        WarSettings wars = new WarSettings(settings());

        assertThat(values)
                .containsEntry("helixcore:wars", true)
                .containsEntry("helixcore:war-warning-hours", 24)
                .containsEntry("helixcore:wars-declared", 1);
        values.put("helixcore:wars", false);
        assertThat(wars.allowed()).isFalse();
        assertThat(wars.warningHours()).isEqualTo(24);
        assertThat(wars.declaredAtOnce()).isEqualTo(1);
        values.put("helixcore:war-warning-hours", 5);
        assertThat(wars.warningHours()).isEqualTo(5);
        values.put("helixcore:wars-declared", 3);
        assertThat(wars.declaredAtOnce()).isEqualTo(3);
    }
}
