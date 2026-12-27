package net.ofatech.helixcore.application.offer;

import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

public final class OfferSettings {

    private OfferSettings() {}

    public static Setting<Integer> register(SettingsApi settings) {
        return settings.register(
                        SettingDefinition.server("helixcore", "offer-seconds", SettingType.integer(10, 3600), 120)
                                .named(Text.key("helixcore.offer.setting", "Seconds to choose"))
                                .describedAs(
                                        Text.key(
                                                "helixcore.offer.setting.about",
                                                "How long a player has for a choice that names no time of its own, counted while online."))
                                .inCategory("Abilities"))
                .value();
    }
}
