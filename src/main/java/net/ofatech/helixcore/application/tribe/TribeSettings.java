package net.ofatech.helixcore.application.tribe;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;

/** The settings for tribes as ControlCore server settings. */
public final class TribeSettings implements Supplier<TribeRules> {

    private static final TribeRules DEFAULT = TribeRules.standard();

    private final Setting<Boolean> progress;
    private final Setting<Boolean> newCamps;
    private final Setting<Boolean> villages;
    private final Setting<Boolean> peoples;
    private final Setting<Integer> peoplesPerWorld;
    private final Setting<List<String>> worlds;
    private final Setting<Integer> campLimit;
    private final Setting<Integer> memberLimit;
    private final Setting<Integer> hutLimit;
    private final Setting<Integer> villageMembers;
    private final Setting<Integer> villageHuts;
    private final Setting<Boolean> towns;
    private final Setting<Integer> townMembers;
    private final Setting<Integer> townHuts;
    private final Setting<Integer> apart;
    private final Setting<Integer> spawnGap;
    private final Setting<Integer> radius;
    private final Setting<Integer> banked;
    private final Setting<Integer> replaceHours;
    private final Setting<Integer> groupCamps;
    private final Setting<Boolean> war;

    public TribeSettings(SettingsApi settings) {
        progress = register(
                settings,
                "tribes-progress",
                SettingType.bool(),
                DEFAULT.progress(),
                Text.key("helixcore.tribe.settings.progress", "Tribes make progress"),
                Text.key(
                        "helixcore.tribe.settings.progress.about",
                        "Off stops gathering, building and promotions. Trees already started are finished."));
        newCamps = register(
                settings,
                "tribes-new-camps",
                SettingType.bool(),
                DEFAULT.newCamps(),
                Text.key("helixcore.tribe.settings.new_camps", "New camps in new land"),
                Text.key("helixcore.tribe.settings.new_camps.about", "Camps appear in land generated from now on."));
        villages = register(
                settings,
                "tribes-native-villages",
                SettingType.bool(),
                true,
                Text.key("helixcore.tribe.settings.villages", "Native villages are camps"),
                Text.key(
                        "helixcore.tribe.settings.villages.about",
                        "The game's Trork villages are listed as camps. The game keeps their villagers. Off records no more; those recorded stay listed."));
        peoples = register(
                settings,
                "tribes-race-peoples",
                SettingType.bool(),
                true,
                Text.key("helixcore.tribe.settings.peoples", "Race peoples"),
                Text.key(
                        "helixcore.tribe.settings.peoples.about",
                        "Every race has a kind of camp of its own. Off puts those camps to sleep; they are kept."));
        peoplesPerWorld = register(
                settings,
                "tribes-peoples-per-world",
                SettingType.integer(0, 100),
                4,
                Text.key("helixcore.tribe.settings.peoples_per_world", "Peoples per world"),
                Text.key(
                        "helixcore.tribe.settings.peoples_per_world.about",
                        "How many peoples new land raises in one world, the Trork among them; 0 for all. Every race still gets one tribe of its own."));
        worlds = register(
                settings,
                "tribes-worlds",
                SettingType.textList(20, 100),
                List.copyOf(DEFAULT.worlds()),
                Text.key("helixcore.tribe.settings.worlds", "Worlds with tribes"),
                Text.key("helixcore.tribe.settings.worlds.about", "Instances never get camps."));
        campLimit = register(
                settings,
                "tribes-camp-limit",
                SettingType.integer(0, 1000),
                DEFAULT.campLimit(),
                Text.key("helixcore.tribe.settings.camps", "Camps on the server"),
                Text.key("helixcore.tribe.settings.camps.about", "A lower number removes no camp."));
        memberLimit = register(
                settings,
                "tribes-members",
                SettingType.integer(1, 32),
                DEFAULT.memberLimit(),
                Text.key("helixcore.tribe.settings.members", "Members per camp"),
                Text.key("helixcore.tribe.settings.members.about", "A lower number removes nobody."));
        hutLimit = register(
                settings,
                "tribes-huts",
                SettingType.integer(0, 2),
                DEFAULT.hutLimit(),
                Text.key("helixcore.tribe.settings.huts", "Huts per camp"),
                Text.key("helixcore.tribe.settings.huts.about", "A lower number removes no hut."));
        villageMembers = register(
                settings,
                "tribes-village-members",
                SettingType.integer(1, 32),
                DEFAULT.villageMembers(),
                Text.key("helixcore.tribe.settings.village_members", "Members per village"),
                Text.key("helixcore.tribe.settings.village_members.about", "A lower number removes nobody."));
        villageHuts = register(
                settings,
                "tribes-village-huts",
                SettingType.integer(0, 4),
                DEFAULT.villageHuts(),
                Text.key("helixcore.tribe.settings.village_huts", "Huts per village"),
                Text.key("helixcore.tribe.settings.village_huts.about", "A lower number removes no hut."));
        towns = register(
                settings,
                "tribes-towns",
                SettingType.bool(),
                true,
                Text.key("helixcore.tribe.settings.towns", "Villages become towns"),
                Text.key("helixcore.tribe.settings.towns.about", "Off makes no new towns; a town stays one."));
        townMembers = register(
                settings,
                "tribes-town-members",
                SettingType.integer(1, 32),
                DEFAULT.townMembers(),
                Text.key("helixcore.tribe.settings.town_members", "Members per town"),
                Text.key("helixcore.tribe.settings.town_members.about", "A lower number removes nobody."));
        townHuts = register(
                settings,
                "tribes-town-huts",
                SettingType.integer(0, 8),
                DEFAULT.townHuts(),
                Text.key("helixcore.tribe.settings.town_huts", "Huts per town"),
                Text.key("helixcore.tribe.settings.town_huts.about", "A lower number removes no hut."));
        apart = register(
                settings,
                "tribes-camp-distance",
                SettingType.integer(64, 10_000),
                DEFAULT.apart(),
                Text.key("helixcore.tribe.settings.distance", "Least distance between camps"),
                Text.key("helixcore.tribe.settings.distance.about", "In blocks. It only counts for new camps."));
        spawnGap = register(
                settings,
                "tribes-spawn-distance",
                SettingType.integer(0, 10_000),
                DEFAULT.spawnGap(),
                Text.key("helixcore.tribe.settings.spawn", "Least distance from the spawn point"),
                Text.key("helixcore.tribe.settings.spawn.about", "In blocks. It only counts for new camps."));
        radius = register(
                settings,
                "tribes-tree-radius",
                SettingType.integer(16, 96),
                DEFAULT.radius(),
                Text.key("helixcore.tribe.settings.radius", "Tree search radius"),
                Text.key("helixcore.tribe.settings.radius.about", "How many blocks from its centre a camp cuts."));
        banked = register(
                settings,
                "tribes-banked-fellings",
                SettingType.integer(0, 100),
                DEFAULT.banked(),
                Text.key("helixcore.tribe.settings.banked", "Trees saved up while away"),
                Text.key(
                        "helixcore.tribe.settings.banked.about",
                        "How many trees' worth of work a camp saves up while its land is not loaded."));
        replaceHours = register(
                settings,
                "tribes-hut-hours",
                SettingType.integer(0, 1000),
                DEFAULT.replaceHours(),
                Text.key("helixcore.tribe.settings.hut_hours", "Hours before a lost hut is replaced"),
                Text.key("helixcore.tribe.settings.hut_hours.about", "Hours the camp has been running."));
        groupCamps = register(
                settings,
                "tribes-group-camps",
                SettingType.integer(0, 100),
                1,
                Text.key("helixcore.tribe.settings.group_camps", "Befriended camps per group"),
                Text.key("helixcore.tribe.settings.group_camps.about", "A lower number ends no tie."));
        war = register(
                settings,
                "tribes-war",
                SettingType.bool(),
                false,
                Text.key("helixcore.tribe.settings.war", "Camp warriors fight in group wars"),
                Text.key(
                        "helixcore.tribe.settings.war.about",
                        "Warriors of a befriended camp attack its group's war enemies who come close."));
    }

    private static <T> Setting<T> register(
            SettingsApi settings, String key, SettingType<T> type, T byDefault, Text name, Text about) {
        return settings.register(SettingDefinition.server("helixcore", key, type, byDefault)
                        .named(name)
                        .describedAs(about)
                        .inCategory("Tribes"))
                .value();
    }

    public int campsPerGroup() {
        return groupCamps.get();
    }

    public boolean peoples() {
        return peoples.get();
    }

    public int peoplesPerWorld() {
        return peoplesPerWorld.get();
    }

    public boolean towns() {
        return towns.get();
    }

    public boolean warriorsFight() {
        return war.get();
    }

    public boolean villages() {
        return villages.get();
    }

    @Override
    public TribeRules get() {
        return new TribeRules(
                progress.get(),
                newCamps.get(),
                new LinkedHashSet<>(worlds.get()),
                campLimit.get(),
                apart.get(),
                spawnGap.get(),
                DEFAULT.members(),
                memberLimit.get(),
                hutLimit.get(),
                DEFAULT.trees(),
                radius.get(),
                banked.get(),
                replaceHours.get(),
                villageMembers.get(),
                villageHuts.get(),
                townMembers.get(),
                townHuts.get());
    }
}
