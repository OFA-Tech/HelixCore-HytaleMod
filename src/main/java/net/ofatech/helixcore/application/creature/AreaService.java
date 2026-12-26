package net.ofatech.helixcore.application.creature;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.AreasApi;
import net.ofatech.helixcore.domain.model.creature.Area;

/**
 * The level range of a world: packs give one while their packs load, and an admin sets or removes one with a
 * command. The admin's area wins over a pack's; removing it brings the pack's back. Kept in a file of HelixCore's,
 * so an admin's area survives a restart.
 */
public final class AreaService implements AreasApi {

    private static final Gson GSON = new Gson();
    private static final Type LIST = new TypeToken<List<Area>>() {}.getType();

    private final Save save;
    private final BiConsumer<String, Throwable> errors;
    private final Map<String, Area> packs = new TreeMap<>();
    private final Map<String, Area> admins = new TreeMap<>();
    private final Map<String, List<String>> hunterOverrides = new TreeMap<>();
    private final Setting<Integer> hunterLevelMargin;
    private final Setting<Integer> hunterCooldownMinutes;

    public AreaService(Save save, BiConsumer<String, Throwable> errors, SettingsApi settings) {
        this.save = save;
        this.errors = errors;
        hunterLevelMargin = settings.register(SettingDefinition.server(
                                "helixcore", "hunter_level_margin", SettingType.integer(1, Integer.MAX_VALUE), 10)
                        .named(Text.key("helixcore.settings.hunter_level_margin", "Hunter level margin"))
                        .describedAs(Text.key(
                                "helixcore.settings.hunter_level_margin_about",
                                "How many levels above an area's maximum draw its hunters."))
                        .inCategory(Text.key("helixcore.settings.hunters", "Hunters")))
                .value();
        hunterCooldownMinutes = settings.register(SettingDefinition.server(
                                "helixcore", "hunter_cooldown_minutes", SettingType.integer(1, Integer.MAX_VALUE), 30)
                        .named(Text.key("helixcore.settings.hunter_cooldown_minutes", "Hunter cooldown in minutes"))
                        .describedAs(Text.key(
                                "helixcore.settings.hunter_cooldown_minutes_about",
                                "The minimum time between attempts to send a hunter to the same player."))
                        .inCategory(Text.key("helixcore.settings.hunters", "Hunters")))
                .value();
        admins.putAll(load());
    }

    /** A pack gives a world a level range while its packs load; the last pack to name a world wins. */
    public synchronized void packArea(Area area) {
        packs.put(area.world(), area);
        hunterOverrides.remove(area.world());
    }

    @Override
    public synchronized Optional<Area> area(String world) {
        if (world == null) {
            return Optional.empty();
        }
        Area admin = admins.get(world);
        return Optional.ofNullable(admin == null ? packs.get(world) : admin);
    }

    @Override
    public synchronized List<String> hunterRoles(String world) {
        Area pack = world == null ? null : packs.get(world);
        return pack == null ? List.of() : hunterOverrides.getOrDefault(world, pack.hunters());
    }

    @Override
    public synchronized Result<Void> setHunterRoles(String world, List<String> roles) {
        Area pack = world == null ? null : packs.get(world);
        if (pack == null
                || pack.hunters().isEmpty()
                || roles == null
                || !pack.hunters().containsAll(roles)) {
            return Result.failure(Error.validation(
                    "Areas.HunterRolesNotInPack",
                    Text.key(
                            "helixcore.refusal.hunter_roles_not_in_pack",
                            "Only roles listed by this area's pack can hunt here.")));
        }
        hunterOverrides.put(world, roles.stream().distinct().toList());
        return Result.success(null);
    }

    @Override
    public Setting<Integer> hunterLevelMargin() {
        return hunterLevelMargin;
    }

    @Override
    public Setting<Integer> hunterCooldownMinutes() {
        return hunterCooldownMinutes;
    }

    @Override
    public synchronized Result<Void> setArea(String world, int lowest, int highest) {
        if (lowest < 1) {
            return Result.failure(Error.validation(
                    "Areas.BadLowest",
                    Text.key("helixcore.refusal.area_bad_lowest", "The lowest level must be 1 or more.")));
        }
        if (lowest > highest) {
            return Result.failure(Error.validation(
                    "Areas.LowestAboveHighest",
                    Text.key(
                            "helixcore.refusal.area_lowest_above_highest",
                            "The lowest level may not be above the highest.")));
        }
        Area next = new Area(world, lowest, highest);
        var copy = new TreeMap<>(admins);
        copy.put(world, next);
        return keep(copy);
    }

    @Override
    public synchronized Result<Void> removeArea(String world) {
        var copy = new TreeMap<>(admins);
        copy.remove(world);
        return keep(copy);
    }

    // Saved first: what could not be saved does not apply.
    private Result<Void> keep(Map<String, Area> next) {
        if (save.write(GSON.toJson(new ArrayList<>(next.values()))).isSuccess()) {
            admins.clear();
            admins.putAll(next);
            return Result.success(null);
        }
        return Result.failure(Error.conflict(
                "Areas.NotSaved",
                Text.key("refusal.levels_not_saved", "That could not be saved, so nothing changed.")));
    }

    private Map<String, Area> load() {
        Optional<String> json = save.read();
        if (json.isEmpty()) {
            return Map.of();
        }
        try {
            List<Area> read = GSON.fromJson(json.get(), LIST);
            if (read == null) {
                return Map.of();
            }
            Map<String, Area> byWorld = new TreeMap<>();
            read.forEach(area -> byWorld.put(area.world(), area));
            return byWorld;
        } catch (RuntimeException e) {
            errors.accept("Could not read the areas in " + save, e);
            return Map.of();
        }
    }
}
