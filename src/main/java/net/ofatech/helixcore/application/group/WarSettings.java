package net.ofatech.helixcore.application.group;

import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;

/** The rules of war as ControlCore server settings. */
public final class WarSettings implements WarRules {

    private final Setting<Boolean> allowed;
    private final Setting<Integer> warningHours;
    private final Setting<Integer> declaredAtOnce;

    public WarSettings(SettingsApi settings) {
        allowed = register(
                settings,
                "wars",
                SettingType.bool(),
                DEFAULT.allowed(),
                "Wars between groups",
                "Whether groups can declare war. Switching it off ends every war.");
        warningHours = register(
                settings,
                "war-warning-hours",
                SettingType.integer(0, 168),
                DEFAULT.warningHours(),
                "Hours before a war starts",
                "How long after the declaration the fighting starts. Wars already declared keep their hour.");
        declaredAtOnce = register(
                settings,
                "wars-declared",
                SettingType.integer(0, 100),
                DEFAULT.declaredAtOnce(),
                "Wars declared at a time",
                "How many wars a group can have declared at once. 0 is no limit. Being declared on does not count.");
    }

    private static <T> Setting<T> register(
            SettingsApi settings, String key, SettingType<T> type, T byDefault, String name, String description) {
        return settings.register(SettingDefinition.server("helixcore", key, type, byDefault)
                        .named(name)
                        .describedAs(description)
                        .inCategory("Groups"))
                .value();
    }

    @Override
    public boolean allowed() {
        return allowed.get();
    }

    @Override
    public int warningHours() {
        return warningHours.get();
    }

    @Override
    public int declaredAtOnce() {
        return declaredAtOnce.get();
    }
}
