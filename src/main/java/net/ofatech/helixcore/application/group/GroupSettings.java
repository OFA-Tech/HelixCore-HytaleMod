package net.ofatech.helixcore.application.group;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.helixcore.domain.model.group.Group;

/** The group limits as ControlCore server settings, one more for every type of group registered. */
public final class GroupSettings implements GroupLimits {

    private static final int MOST = 100;

    private final SettingsApi settings;
    private final Setting<Integer> perPlayer;
    private final Setting<Integer> otherBonus;
    private final Map<String, Setting<Integer>> perType = new ConcurrentHashMap<>();

    /**
     * @param bonusChanged called when an admin changed what the other groups give
     */
    public GroupSettings(SettingsApi settings, Runnable bonusChanged) {
        this.settings = settings;
        perPlayer = register(
                "groups-per-player",
                DEFAULT.perPlayer(),
                "Groups per player",
                "How many groups a player can be in. 0 is no limit. Lowering it removes nobody.");
        otherBonus = register(
                "other-group-bonus",
                DEFAULT.otherBonusPercent(),
                "Bonus from other groups (%)",
                "How much of the number bonuses of the groups that are not their main one a player gets.");
        otherBonus.onChange(change -> bonusChanged.run());
    }

    private Setting<Integer> register(String key, int byDefault, String name, String description) {
        return settings.register(SettingDefinition.server("helixcore", key, SettingType.integer(0, MOST), byDefault)
                        .named(name)
                        .describedAs(description)
                        .inCategory("Groups"))
                .value();
    }

    @Override
    public void added(Group.Type type) {
        // Two types whose ids differ only in characters a setting's key cannot have share one setting.
        String id = type.id().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "-");
        perType.put(
                type.id(),
                register(
                        "group-limit-" + id.substring(0, Math.min(id.length(), 100)),
                        Math.min(type.perPlayer(), MOST),
                        "Groups per player: " + type.name(),
                        "How many groups of this kind a player can be in. 0 is no limit. Lowering it removes nobody."));
    }

    @Override
    public int perType(Group.Type type) {
        Setting<Integer> limit = perType.get(type.id());
        return limit == null ? type.perPlayer() : limit.get();
    }

    @Override
    public int perPlayer() {
        return perPlayer.get();
    }

    @Override
    public int otherBonusPercent() {
        return otherBonus.get();
    }
}
