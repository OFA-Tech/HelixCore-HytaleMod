package net.ofatech.helixcore.application.summon;

import java.time.Duration;
import java.util.Optional;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.ability.ItemCost;

/** How many creatures may have a saved record. */
public final class SummonSettings {

    private static final String CATEGORY = "Creatures";

    private final Setting<Integer> player;
    private final Setting<Integer> server;

    private final Setting<Integer> group;

    private final Setting<Integer> reviveMinutes;
    private final Setting<String> reviveItem;
    private final Setting<Integer> reviveCount;
    private final Setting<Integer> callWait;
    private final Setting<Boolean> rideTrust;

    public SummonSettings(SettingsApi settings) {
        reviveMinutes = settings.register(SettingDefinition.server(
                                "helixcore", "creature_revive_minutes", SettingType.integer(0, 100_000), 10)
                        .named("Minutes before a dead creature can be revived")
                        .describedAs("Counted from its death, also while the server is off.")
                        .inCategory(CATEGORY))
                .value();
        reviveItem = settings.register(SettingDefinition.server(
                                "helixcore", "creature_revive_item", SettingType.text(100), "Ingredient_Life_Essence")
                        .named("Item that revives a creature")
                        .describedAs("The id of the item it takes. Empty makes reviving free.")
                        .inCategory(CATEGORY))
                .value();
        reviveCount = settings.register(SettingDefinition.server(
                                "helixcore", "creature_revive_count", SettingType.integer(0, 10_000), 20)
                        .named("Items to revive a creature")
                        .describedAs("How many of that item. 0 makes reviving free.")
                        .inCategory(CATEGORY))
                .value();
        callWait = settings.register(SettingDefinition.server(
                                "helixcore", "creature_call_wait_seconds", SettingType.integer(0, 86_400), 0)
                        .named("Seconds before a creature can be called again")
                        .describedAs("Counted from its last call. 0 makes no wait.")
                        .inCategory(CATEGORY))
                .value();
        rideTrust = settings.register(
                        SettingDefinition.server("helixcore", "creature_ride_trust", SettingType.bool(), false)
                                .named(Text.key("helixcore.summon.settings.ride", "Riding needs familiarity"))
                                .describedAs(
                                        Text.key(
                                                "helixcore.summon.settings.ride.about",
                                                "An adopted creature lets a rider on only when half familiar with them and not hostile. Hytale's tamed horse, camel and ram remember nobody unless a pack gives them rules, so they are ridden as before."))
                                .inCategory(CATEGORY))
                .value();
        group = settings.register(
                        SettingDefinition.server("helixcore", "creatures_per_group", SettingType.integer(0, 1000), 200)
                                .named("Creatures per group")
                                .describedAs("How many creatures one group can own. Those it has, are kept.")
                                .inCategory(CATEGORY))
                .value();
        player = settings.register(SettingDefinition.server(
                                "helixcore", "creatures_per_player", SettingType.integer(0, 1000), 30)
                        .named("Named creatures per player")
                        .describedAs("How many of their creatures one player can name. Those there are, are kept.")
                        .inCategory(CATEGORY))
                .value();
        server = settings.register(SettingDefinition.server(
                                "helixcore", "creatures_per_server", SettingType.integer(0, 100_000), 5000)
                        .named("Named creatures on the server")
                        .describedAs("How many named creatures there can be in all. Those there are, are kept.")
                        .inCategory(CATEGORY))
                .value();
    }

    public boolean rideTrust() {
        return rideTrust.get();
    }

    public Duration reviveWait() {
        return Duration.ofMinutes(reviveMinutes.get());
    }

    public Duration callWait() {
        return Duration.ofSeconds(callWait.get());
    }

    public Optional<ItemCost> reviveCost() {
        String item = reviveItem.get().strip();
        int count = reviveCount.get();
        return item.isEmpty() || count == 0 ? Optional.empty() : Optional.of(new ItemCost(item, count));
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
