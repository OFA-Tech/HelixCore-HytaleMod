package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import org.junit.jupiter.api.Test;

class TribeSettingsTest {

    private final Map<String, Object> values = new HashMap<>();
    private final TribeSettings settings = new TribeSettings(api());

    @Test
    void theDefaultsAreTheStandardRules() {
        assertThat(settings.get()).isEqualTo(TribeRules.standard());
    }

    @Test
    void eachSettingReachesItsOwnRule() {
        values.put("helixcore:tribes-progress", false);
        values.put("helixcore:tribes-new-camps", false);
        values.put("helixcore:tribes-worlds", List.of("other"));
        values.put("helixcore:tribes-camp-limit", 11);
        values.put("helixcore:tribes-camp-distance", 111);
        values.put("helixcore:tribes-spawn-distance", 12);
        values.put("helixcore:tribes-members", 13);
        values.put("helixcore:tribes-huts", 1);
        values.put("helixcore:tribes-tree-radius", 17);
        values.put("helixcore:tribes-banked-fellings", 14);
        values.put("helixcore:tribes-hut-hours", 15);
        values.put("helixcore:tribes-town-members", 25);
        values.put("helixcore:tribes-town-huts", 7);

        assertThat(settings.get())
                .isEqualTo(new TribeRules(
                        false, false, Set.of("other"), 11, 111, 12, 4, 13, 1, 3, 17, 14, 15, 16, 4, 25, 7));
    }

    @Test
    void theSizeOfAVillageIsASetting() {
        values.put("helixcore:tribes-village-members", 9);
        values.put("helixcore:tribes-village-huts", 1);

        assertThat(settings.get().villageMembers()).isEqualTo(9);
        assertThat(settings.get().villageHuts()).isEqualTo(1);
    }

    @Test
    void theGamesVillagesAreCampsUntilAnAdminSwitchesThatOff() {
        assertThat(settings.villages()).isTrue();
        values.put("helixcore:tribes-native-villages", false);
        assertThat(settings.villages()).isFalse();
    }

    @Test
    void everyRaceHasAPeopleUntilAnAdminSwitchesThatOff() {
        assertThat(settings.peoples()).isTrue();
        values.put("helixcore:tribes-race-peoples", false);
        assertThat(settings.peoples()).isFalse();
    }

    @Test
    void townsAreOnUntilAnAdminSwitchesThemOff() {
        assertThat(settings.towns()).isTrue();
        values.put("helixcore:tribes-towns", false);
        assertThat(settings.towns()).isFalse();
    }

    @Test
    void warriorsFightInGroupWarsOnlyWhenSwitchedOn() {
        assertThat(settings.warriorsFight()).isFalse();
        values.put("helixcore:tribes-war", true);
        assertThat(settings.warriorsFight()).isTrue();
    }

    private SettingsApi api() {
        return proxy(SettingsApi.class, (method, args) -> {
            SettingDefinition<?> definition = (SettingDefinition<?>) args[0];
            String id = definition.id().toString();
            values.putIfAbsent(id, definition.defaultValue());
            return Result.success(proxy(Setting.class, (called, with) -> values.get(id)));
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
}
