package net.ofatech.helixcore.application.summon;

import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;

/** How many creatures may have a saved record. */
public final class SummonSettings {

    private final Setting<Integer> player;
    private final Setting<Integer> server;

    private final Setting<Integer> group;

    public SummonSettings(SettingsApi settings) {
        group = settings.register(
                        SettingDefinition.server("helixcore", "creatures_per_group", SettingType.integer(0, 1000), 200)
                                .named("Creatures per group")
                                .describedAs("How many creatures one group can own. Those it has, are kept.")
                                .inCategory("Creatures"))
                .value();
        player = settings.register(SettingDefinition.server(
                                "helixcore", "creatures_per_player", SettingType.integer(0, 1000), 30)
                        .named("Named creatures per player")
                        .describedAs("How many of their creatures one player can name. Those there are, are kept.")
                        .inCategory("Creatures"))
                .value();
        server = settings.register(SettingDefinition.server(
                                "helixcore", "creatures_per_server", SettingType.integer(0, 100_000), 5000)
                        .named("Named creatures on the server")
                        .describedAs("How many named creatures there can be in all. Those there are, are kept.")
                        .inCategory("Creatures"))
                .value();
    }

    public int perPlayer() {
        return player.get();
    }

    public int perGroup() {
        return group.get();
    }

    public int perServer() {
        return server.get();
    }
}
