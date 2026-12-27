package net.ofatech.helixcore.application.need;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.AgingApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.need.Aging;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.infrastructure.persistence.SafeFile;

/** The ages of players and of the items they carry. An admin may set how long a year is in an age and what a
 * trait gains per whole year; the overrides are kept in a file of HelixCore's, the pack is never written. */
public final class AgingService implements AgingApi {

    private static final String SOURCE = "aging:";
    // Items are looked at this often: turning wine is not urgent, and every look walks an inventory.
    private static final int ITEMS_EVERY_SECONDS = 10;
    private static final Gson GSON = new Gson();
    private static final long MOST_YEAR_DAYS = Integer.MAX_VALUE;

    private final Entries<Aging> agings;
    private final Entries<Aging.OfItem> items;
    private final StateStore<Aging.State> store;
    private final PowersApi powers;
    private final PlayerFacts facts;
    private final PlayerItems inventory;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final BiConsumer<PlayerId, String> signal;
    private final NeedService.Warnings notices;
    // "player|aging" -> the age in days last given for, so that powers are set when a day passes and not
    // every second.
    private final Map<String, Long> given = new ConcurrentHashMap<>();
    private final Map<PlayerId, Integer> seconds = new ConcurrentHashMap<>();
    // Whose powers were set before an admin's change.
    private final java.util.Set<String> stale = ConcurrentHashMap.newKeySet();
    // What an admin set for an age, kept in a file: the year length and, per trait, the gain and cap.
    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    private final Map<String, AdminAging> overrides = new TreeMap<>();
    private boolean writable = true;

    public AgingService(
            Tables tables,
            StateStore<Aging.State> store,
            PowersApi powers,
            PlayerFacts facts,
            PlayerItems inventory,
            BiConsumer<PlayerId, List<Action>> actions,
            BiConsumer<PlayerId, String> signal,
            NeedService.Warnings notices,
            Save save,
            Path file,
            BiConsumer<String, Throwable> errors) {
        agings = new Entries<>(tables, "agings", "Ages");
        items = new Entries<>(tables, "aging-items", "Items that age");
        this.store = store;
        this.powers = powers;
        this.facts = facts;
        this.inventory = inventory;
        this.actions = actions;
        this.signal = signal;
        this.notices = notices;
        this.save = save;
        this.file = file;
        this.errors = errors;
        load();
    }

    @Override
    public Subscription register(String modId, int priority, Aging aging) {
        return agings.put(modId, priority, aging.id(), aging);
    }

    @Override
    public Subscription register(String modId, int priority, Aging.OfItem aging) {
        return items.put(modId, priority, aging.item().toLowerCase(java.util.Locale.ROOT), aging);
    }

    @Override
    public long age(PlayerId player, String agingId) {
        Aging aging = agings.get(agingId);
        return aging == null ? 0 : aging.age(store.load(player), facts.day(player));
    }

    @Override
    public synchronized void add(PlayerId player, String agingId, long days) {
        Aging.State state = store.load(player);
        if (agings.containsKey(agingId) && state.began(agingId)) {
            store.save(player, state.added(agingId, days));
        }
    }

    @Override
    public synchronized Result<Optional<java.time.Duration>> yearDays(String agingId) {
        if (!validId(agingId)) {
            return Result.failure(badAge());
        }
        AdminAging admin = overrides.get(agingId);
        if (admin != null && admin.yearDays() != null) {
            return Result.success(Optional.of(java.time.Duration.ofDays(admin.yearDays())));
        }
        Aging aging = agings.get(agingId);
        return Result.success(aging == null ? Optional.empty() : aging.yearDays());
    }

    @Override
    public synchronized Result<Void> setYearDays(String agingId, long days) {
        if (!validId(agingId)) {
            return Result.failure(badAge());
        }
        Aging aging = agings.get(agingId);
        if (aging == null) {
            return Result.failure(noSuchAge());
        }
        if (!aging.yearDays().isPresent()) {
            return Result.failure(notAYear());
        }
        if (days < 1 || days > MOST_YEAR_DAYS) {
            return Result.failure(badDays());
        }
        var next = new TreeMap<>(overrides);
        AdminAging admin = next.get(agingId);
        next.put(agingId, new AdminAging(agingId, days, admin == null ? Map.of() : new TreeMap<>(admin.traits())));
        return keep(next);
    }

    @Override
    public synchronized Result<Void> clearYearDays(String agingId) {
        if (!validId(agingId)) {
            return Result.failure(badAge());
        }
        var next = new TreeMap<>(overrides);
        AdminAging admin = next.get(agingId);
        if (admin != null && admin.yearDays() != null) {
            next.put(agingId, new AdminAging(agingId, null, admin.traits()));
            return keep(next);
        }
        Aging aging = agings.get(agingId);
        if (aging == null) {
            return Result.failure(noSuchAge());
        }
        if (!aging.yearDays().isPresent()) {
            return Result.failure(notAYear());
        }
        return Result.success(null);
    }

    @Override
    public synchronized Result<Optional<YearGain>> yearGain(String agingId, String traitId) {
        if (!validId(agingId) || !validId(traitId)) {
            return Result.failure(validId(agingId) ? noSuchTrait() : badAge());
        }
        AdminAging admin = overrides.get(agingId);
        TraitGain override = admin == null ? null : admin.traits().get(traitId);
        Aging aging = agings.get(agingId);
        if (aging == null) {
            return Result.failure(noSuchAge());
        }
        Aging.Growth growth = growth(aging, traitId);
        if (growth == null || growth.perYear() == 0) {
            return Result.failure(noSuchTrait());
        }
        double gain = override == null ? growth.perYear() : override.gain();
        double cap = override == null ? growth.most() : override.cap();
        return Result.success(Optional.of(new YearGain(gain, cap)));
    }

    @Override
    public synchronized Result<Void> setYearGain(String agingId, String traitId, double gain, double cap) {
        if (!validId(agingId)) {
            return Result.failure(badAge());
        }
        if (!validId(traitId)) {
            return Result.failure(noSuchTrait());
        }
        Aging aging = agings.get(agingId);
        if (aging == null) {
            return Result.failure(noSuchAge());
        }
        Aging.Growth growth = growth(aging, traitId);
        if (growth == null || growth.perYear() == 0) {
            return Result.failure(noSuchTrait());
        }
        if (!Double.isFinite(gain)) {
            return Result.failure(badGain());
        }
        if (!capFits(gain, cap)) {
            return Result.failure(badCap());
        }
        var next = new TreeMap<>(overrides);
        AdminAging admin = next.get(agingId);
        Map<String, TraitGain> traits = admin == null ? new TreeMap<>() : new TreeMap<>(admin.traits());
        traits.put(traitId, new TraitGain(gain, cap));
        next.put(agingId, new AdminAging(agingId, admin == null ? null : admin.yearDays(), traits));
        return keep(next);
    }

    @Override
    public synchronized Result<Void> clearYearGain(String agingId, String traitId) {
        if (!validId(agingId)) {
            return Result.failure(badAge());
        }
        if (!validId(traitId)) {
            return Result.failure(noSuchTrait());
        }
        var next = new TreeMap<>(overrides);
        AdminAging admin = next.get(agingId);
        Map<String, TraitGain> traits = admin == null ? new TreeMap<>() : new TreeMap<>(admin.traits());
        boolean had = traits.remove(traitId) != null;
        if (had) {
            next.put(agingId, new AdminAging(agingId, admin == null ? null : admin.yearDays(), traits));
            return keep(next);
        }
        Aging aging = agings.get(agingId);
        if (aging == null) {
            return Result.failure(noSuchAge());
        }
        if (growth(aging, traitId) == null || growth(aging, traitId).perYear() == 0) {
            return Result.failure(noSuchTrait());
        }
        return Result.success(null);
    }

    /**
     * @return what a player's ages are now, in id order: each one's name with its days and its stage
     */
    public Map<String, String> current(PlayerId player) {
        Map<String, String> found = new LinkedHashMap<>();
        Aging.State state = store.load(player);
        long today = facts.day(player);
        for (Aging aging : agings.values()) {
            if (state.began(aging.id()) && powers.trait(player, aging.id()) > 0) {
                long age = aging.age(state, today);
                int stage = aging.stageAt(age);
                found.put(
                        aging.name(),
                        age + " day(s)"
                                + (stage < 0
                                        ? ""
                                        : ", " + aging.stages().get(stage).name()));
            }
        }
        return found;
    }

    /**
     * Called every second for one online player, on their world thread: their ages go on, pass their stages
     * and give what they give, and the items they carry turn when their time has come.
     */
    public void tick(PlayerId player) {
        List<Runnable> later = new ArrayList<>();
        long today = facts.day(player);
        try (var _ = Later.hold()) {
            synchronized (this) {
                for (Aging aging : agings.values()) {
                    Later.guarded(() -> step(player, aging, today, later));
                }
            }
            // Outside the lock: an action may fire a signal that comes back here.
            later.forEach(Later::run);
            if (!items.isEmpty() && seconds.merge(player, 1, Integer::sum) % ITEMS_EVERY_SECONDS == 0) {
                Later.run(() -> inventory.age(player, items.all(), today));
            }
        }
    }

    private void step(PlayerId player, Aging aging, long today, List<Runnable> later) {
        String key = player.value() + "|" + aging.id();
        Aging.State state = store.load(player);
        if (powers.trait(player, aging.id()) <= 0) {
            if (given.remove(key) != null) {
                give(player, aging);
            }
            if (!aging.keeps() && state.began(aging.id())) {
                store.save(player, state.without(aging.id()));
            }
            return;
        }
        if (!state.began(aging.id())) {
            state = state.began(aging.id(), today);
            store.save(player, state);
        } else if (aging.playedDay().isPresent()) {
            state = state.played(aging.id(), 1);
            store.save(player, state);
        }
        long age = aging.age(state, today);
        int stage = aging.stageAt(age);
        if (stage >= 0 && stage > state.reached().getOrDefault(aging.id(), -1)) {
            store.save(player, state.reached(aging.id(), stage));
            Aging.Stage reached = aging.stages().get(stage);
            if (!reached.notice().isEmpty()) {
                Later.run(() -> notices.post(player, aging.name(), reached.notice()));
            }
            later.add(() -> signal.accept(player, "aged:" + aging.id() + ":" + reached.name()));
            if (!reached.onEnter().isEmpty()) {
                later.add(() -> actions.accept(player, reached.onEnter()));
            }
        }
        Long before = given.put(key, age);
        if (stale.remove(key) || before == null || before != age) {
            give(player, aging);
        }
    }

    private void give(PlayerId player, Aging aging) {
        Later.run(() ->
                Newest.give(() -> gives(player, aging), gives -> powers.set(player, SOURCE + aging.id(), gives)));
    }

    private synchronized List<Contribution> gives(PlayerId player, Aging aging) {
        Long age = given.get(player.value() + "|" + aging.id());
        return age == null ? List.of() : gives(age, aging);
    }

    private List<Contribution> gives(long age, Aging aging) {
        AdminAging admin = overrides.get(aging.id());
        return (admin == null ? aging : admin.over(aging)).gives(age);
    }

    private static Aging.Growth growth(Aging aging, String traitId) {
        return aging.grows().stream()
                .filter(g -> g.traitId().equals(traitId))
                .findFirst()
                .orElse(null);
    }

    /** Drops what is kept in memory for a player who left; their ages stay saved. */
    public void forget(PlayerId player) {
        seconds.remove(player);
        given.keySet().removeIf(key -> key.startsWith(player.value() + "|"));
    }

    // The cap is how far the growth may go, so it sits on the same side of zero as the gain.
    private static boolean capFits(double gain, double cap) {
        return Double.isFinite(cap) && (gain < 0 ? cap <= 0 : cap >= 0);
    }

    private static boolean validId(String id) {
        return id != null && !id.isBlank();
    }

    private static Error badAge() {
        return Error.validation("Aging.BadAge", Text.key("helixcore.refusal.age_bad_age", "Enter an age."));
    }

    private static Error noSuchAge() {
        return Error.notFound(
                "Aging.NoSuchAge", Text.key("helixcore.refusal.age_no_such_age", "There is no age by that name."));
    }

    private static Error notAYear() {
        return Error.conflict("Aging.NotAYear", Text.key("helixcore.refusal.age_not_a_year", "That age has no years."));
    }

    private static Error badDays() {
        return Error.validation(
                "Aging.BadDays", Text.key("helixcore.refusal.age_bad_days", "A year needs at least a day."));
    }

    private static Error noSuchTrait() {
        return Error.notFound(
                "Aging.NoSuchTrait",
                Text.key("helixcore.refusal.age_no_such_trait", "That age does not grow that trait per year."));
    }

    private static Error badGain() {
        return Error.validation(
                "Aging.BadGain", Text.key("helixcore.refusal.age_bad_gain", "The gain must be a number."));
    }

    private static Error badCap() {
        return Error.validation(
                "Aging.BadCap",
                Text.key(
                        "helixcore.refusal.age_bad_cap",
                        "The cap must be 0 or more, or 0 or less for a gain below 0."));
    }

    // Saved first: what could not be saved does not apply.
    private Result<Void> keep(Map<String, AdminAging> next) {
        if (save == null) {
            return Result.failure(Error.conflict(
                    "Aging.NotSaved",
                    Text.key("helixcore.refusal.age_not_saved", "That could not be saved, so nothing changed.")));
        }
        if (writable && save.write(GSON.toJson(new ArrayList<>(next.values()))).isSuccess()) {
            overrides.clear();
            overrides.putAll(next);
            stale.addAll(given.keySet());
            return Result.success(null);
        }
        return Result.failure(Error.conflict(
                "Aging.NotSaved",
                Text.key("helixcore.refusal.age_not_saved", "That could not be saved, so nothing changed.")));
    }

    private void load() {
        if (save == null) {
            return;
        }
        Optional<String> json = save.read();
        if (json.isEmpty()) {
            return;
        }
        JsonArray read;
        try {
            read = Objects.requireNonNull(
                    GSON.fromJson(json.get(), JsonArray.class), "Expected a list of age overrides");
        } catch (RuntimeException e) {
            unread("the age overrides", e);
            return;
        }
        for (int index = 0; index < read.size(); index++) {
            try {
                AdminAging admin = Objects.requireNonNull(
                        GSON.fromJson(read.get(index), AdminAging.class), "Expected an age override");
                overrides.put(admin.id(), admin);
            } catch (RuntimeException e) {
                unread("age override number " + (index + 1), e);
            }
        }
    }

    private void unread(String what, RuntimeException cause) {
        var copy = writable ? SafeFile.keepBroken(file, cause) : Optional.<Path>empty();
        writable = copy.isPresent();
        if (errors == null) {
            return;
        }
        errors.accept(
                "Could not read " + what + " in " + file
                        + copy.map(kept -> "; a copy is kept as " + kept.getFileName())
                                .orElse("; nothing will be saved over it"),
                cause);
    }

    /** What an admin sets for one age, kept in a file: the year length and, per trait, the gain and cap. */
    private record AdminAging(String id, Long yearDays, Map<String, TraitGain> traits) {

        AdminAging {
            if (yearDays != null && (yearDays < 1 || yearDays > MOST_YEAR_DAYS)) {
                throw new IllegalArgumentException("A year cannot be " + yearDays + " days");
            }
            traits = traits == null ? Map.of() : Map.copyOf(traits);
        }

        // Only what the pack still grows per year, and still counts in years, can be changed.
        Aging over(Aging aging) {
            return new Aging(
                    aging.id(),
                    aging.name(),
                    aging.playedDay(),
                    aging.keeps(),
                    yearDays == null || aging.yearDays().isEmpty()
                            ? aging.yearDays()
                            : Optional.of(java.time.Duration.ofDays(yearDays)),
                    aging.stages(),
                    aging.grows().stream()
                            .map(growth -> {
                                TraitGain set = traits.get(growth.traitId());
                                return set == null || growth.perYear() == 0
                                        ? growth
                                        : new Aging.Growth(growth.traitId(), growth.perDay(), set.gain(), set.cap());
                            })
                            .toList());
        }
    }

    /** What one trait gains per whole year and the most it ever adds. */
    private record TraitGain(Double gain, Double cap) {

        TraitGain {
            if (gain == null || cap == null || !Double.isFinite(gain) || !capFits(gain, cap)) {
                throw new IllegalArgumentException("A gain of " + gain + " cannot have a cap of " + cap);
            }
        }
    }
}
