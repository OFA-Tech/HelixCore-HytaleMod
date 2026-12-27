package net.ofatech.helixcore.application.contract;

import java.util.function.Consumer;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;

/** The rules of contracts as ControlCore server settings. */
public final class ContractSettings implements ContractRules {

    private final Setting<Integer> offerDays;
    private final Setting<Integer> openAtOnce;
    private final Setting<Boolean> items;
    private final Setting<Boolean> gear;

    public ContractSettings(SettingsApi settings) {
        offerDays = register(
                settings,
                "contract-offer-days",
                SettingType.integer(1, 30),
                DEFAULT.offerDays(),
                "Days a contract offer stays open",
                "An offer both groups have not signed by then expires.");
        openAtOnce = register(
                settings,
                "contracts-open",
                SettingType.integer(0, 100),
                DEFAULT.openAtOnce(),
                "Contracts at a time",
                "How many contracts a group can have offered or signed at once. 0 is no limit. "
                        + "Offers it only received do not count.");
        items = register(
                settings,
                "contract-items",
                SettingType.bool(),
                DEFAULT.items(),
                "Contracts with items",
                "Off until item payments are proven safe on this server's version of Hytale. "
                        + "What is already handed in can be collected either way.");
        gear = register(
                settings,
                "creature-gear",
                SettingType.bool(),
                DEFAULT.gear(),
                "Creature gear",
                "Off until creature gear is proven safe on this server's version of Hytale. "
                        + "What a creature already carries can still be taken off either way.");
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
    public int offerDays() {
        return offerDays.get();
    }

    @Override
    public int openAtOnce() {
        return openAtOnce.get();
    }

    @Override
    public boolean items() {
        return items.get();
    }

    @Override
    public boolean gear() {
        return gear.get();
    }

    /** Told with the new value whenever the creature-gear setting changes. */
    public void onGearChanged(Consumer<Boolean> onGearChanged) {
        gear.onChange(change -> onGearChanged.accept(Boolean.parseBoolean(change.newValue())));
    }
}
