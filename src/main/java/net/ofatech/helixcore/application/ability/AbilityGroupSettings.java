package net.ofatech.helixcore.application.ability;

import java.util.List;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

/** The admin's list of turned-off ability groups, saved with the server's settings. */
public final class AbilityGroupSettings {

    private AbilityGroupSettings() {}

    public static Setting<List<String>> register(SettingsApi settings, AbilityService abilities) {
        Setting<List<String>> off = settings.register(SettingDefinition.server(
                                "helixcore", "abilities-off", SettingType.textList(100, 100), List.<String>of())
                        .named(Text.key("helixcore.ability_groups.setting", "Abilities turned off"))
                        .describedAs(Text.key(
                                "helixcore.ability_groups.setting.about",
                                "A category, or a category/group. Players keep these abilities but cannot use them."))
                        .inCategory("Abilities"))
                .value();
        abilities.turnedOff(off::get, off::set);
        off.onChange(change -> abilities.groupsChanged());
        return off;
    }
}
