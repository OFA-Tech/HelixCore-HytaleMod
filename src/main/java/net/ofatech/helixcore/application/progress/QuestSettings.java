package net.ofatech.helixcore.application.progress;

import java.util.function.Supplier;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.progress.Routine;

/** When daily and weekly quests start over, as ControlCore server settings. */
public final class QuestSettings implements Supplier<Routine.Reset> {

    private final Setting<String> zone;
    private final Setting<Integer> hour;

    public QuestSettings(SettingsApi settings) {
        zone = settings.register(SettingDefinition.server("helixcore", "quests-reset-zone", SettingType.text(64), "UTC")
                        .named(Text.key("helixcore.quest.settings.zone", "Quest reset time zone"))
                        .describedAs(
                                Text.key(
                                        "helixcore.quest.settings.zone.about",
                                        "Where the reset hour is read, such as UTC or Europe/Lisbon. An unknown name means UTC."))
                        .inCategory("Quests"))
                .value();
        hour = settings.register(SettingDefinition.server(
                                "helixcore", "quests-reset-hour", SettingType.integer(0, 23), 0)
                        .named(Text.key("helixcore.quest.settings.hour", "Quest reset hour"))
                        .describedAs(Text.key(
                                "helixcore.quest.settings.hour.about",
                                "The hour daily quests start over. Weekly ones start over at this hour on Monday."))
                        .inCategory("Quests"))
                .value();
    }

    @Override
    public Routine.Reset get() {
        return Routine.Reset.of(zone.get(), hour.get());
    }
}
