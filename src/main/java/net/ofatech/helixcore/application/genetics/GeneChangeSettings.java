package net.ofatech.helixcore.application.genetics;

import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

/** The admin's say on radiation changing genes: off unless switched on. */
public final class GeneChangeSettings {

    private final Setting<Boolean> on;
    private final Setting<Double> percent;

    public GeneChangeSettings(SettingsApi settings) {
        on = settings.register(SettingDefinition.server("helixcore", "genes-radiation", SettingType.bool(), false)
                        .named(Text.key("helixcore.genes.settings.radiation", "Radiation can change genes"))
                        .describedAs(
                                Text.key(
                                        "helixcore.genes.settings.radiation.about",
                                        "A quick dose of 2.5 Gy from any source may change a gene whose author allows it, so a rival can try to change your genes. Against that: a warning ten minutes before, any medicine, a small chance, once in 30 days, and a cure."))
                        .inCategory("Genetics"))
                .value();
        percent = settings.register(SettingDefinition.server(
                                "helixcore", "genes-radiation-chance", SettingType.decimal(0, 100), 1.0)
                        .named(Text.key("helixcore.genes.settings.chance", "Chance of a gene change (%)"))
                        .describedAs(Text.key(
                                "helixcore.genes.settings.chance.about", "Rolled once for each radiation sickness."))
                        .inCategory("Genetics"))
                .value();
    }

    public BooleanSupplier on() {
        return on::get;
    }

    /** From 0 to 1. */
    public DoubleSupplier chance() {
        return () -> percent.get() / 100;
    }
}
