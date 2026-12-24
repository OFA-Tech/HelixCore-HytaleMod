package net.ofatech.helixcore.application.rival;

import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;

/** The main switch for rivals as a ControlCore server setting; off until an admin switches it on. */
public final class RivalSettings implements BooleanSupplier {

    private final Setting<Boolean> on;

    public RivalSettings(SettingsApi settings) {
        on = settings.register(SettingDefinition.server("helixcore", "rivals", SettingType.bool(), false)
                        .named("Rivals")
                        .describedAs("Whether a creature that kills a player can become their rival and come back."
                                + " Switched off, no rival is made and none returns; those there are, are kept.")
                        .inCategory("Rivals"))
                .value();
    }

    @Override
    public boolean getAsBoolean() {
        return on.get();
    }
}
