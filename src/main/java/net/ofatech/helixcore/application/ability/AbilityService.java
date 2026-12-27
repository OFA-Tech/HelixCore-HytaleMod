package net.ofatech.helixcore.application.ability;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.api.kit.ScriptedAbility;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.LostRefund;
import net.ofatech.helixcore.application.Purchase;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.AbilityRules;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.Charge;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.combo.Combo;
import net.ofatech.helixcore.domain.model.combo.ComboMatch;
import net.ofatech.helixcore.domain.model.combo.ComboMatcher;
import net.ofatech.helixcore.domain.model.combo.InputRecord;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerItems;

public final class AbilityService implements AbilitiesApi {

    private static final int REMEMBERED_INPUTS = 8;
    private static final Text OFF = Text.key("helixcore.refusal.ability_off", "Turned off on this server.");

    private final AbilityStore store;
    private final Energy energy;
    private final Clock clock;
    private final Entries<Ability> abilities;
    private final Map<String, String> scrolls = new java.util.concurrent.ConcurrentHashMap<>();
    // Nothing carried and nothing taken, until the game's inventories are given.
    private volatile PlayerItems inventory = new PlayerItems() {
        @Override
        public java.util.Set<String> worn(PlayerId player) {
            return java.util.Set.of();
        }

        @Override
        public Optional<String> held(PlayerId player) {
            return Optional.empty();
        }

        @Override
        public Optional<Stored> takeHeld(PlayerId player) {
            return Optional.empty();
        }

        @Override
        public Optional<String> bag(PlayerId player, int slot) {
            return Optional.empty();
        }

        @Override
        public Optional<Stored> takeBag(PlayerId player, int slot) {
            return Optional.empty();
        }

        @Override
        public boolean give(PlayerId player, Stored item) {
            return false;
        }

        @Override
        public boolean takeAll(PlayerId player, List<ItemCost> items) {
            return false;
        }
    };
    private final Set<Ability> unlisted = ConcurrentHashMap.newKeySet();
    private volatile java.util.function.Supplier<List<String>> off = List::of;
    private volatile java.util.function.Function<List<String>, Result<Void>> saveOff = names -> Result.success();
    private final Entries<Combo> combos;
    private final Map<PlayerId, Session> sessions = new ConcurrentHashMap<>();
    private final List<Consumer<PlayerId>> listeners = new CopyOnWriteArrayList<>();
    private final List<BiConsumer<PlayerId, String>> signals = new CopyOnWriteArrayList<>();
    private final List<BiFunction<PlayerId, Ability, Optional<String>>> checks = new CopyOnWriteArrayList<>();

    // used: the inputs a match used up, to give back if a price in it is refunded; empty when it used none.
    private record Waiting(ComboMatch match, List<InputRecord> steps, List<InputRecord> used, int broken) {}

    /** One online player's abilities and recent inputs; every change happens while holding its lock. */
    private static final class Session {
        /** What is saved; its grants are the ones given directly (commands, the API). */
        volatile PlayerAbilities saved;
        /** What {@link #owned} said after the last change, for those who may not wait for the lock. */
        volatile Set<String> ownedNow;

        volatile String lastUsed;
        /** Abilities given by a source such as genes or a skill tree; rebuilt by the source, never saved here. */
        final Map<String, Set<String>> sourced = new HashMap<>();

        List<InputRecord> inputs = List.of();
        // Presses whose price is not settled yet, told apart by identity, and the combos that wait for them.
        final Set<InputRecord> unsettled = Collections.newSetFromMap(new IdentityHashMap<>());
        final List<Waiting> waiting = new ArrayList<>();
        // How often the inputs were thrown away; what was used up before that does not come back.
        int broken;

        void breakCombo() {
            inputs = List.of();
            broken++;
        }

        // A charge is on its way to the player's world, and no other press counts until it is back.
        boolean paying;

        /** When each charged ability that is charging now was started; never saved. */
        final Map<String, Instant> charging = new HashMap<>();
        /** Slot keys down now, and releases that came before their press. */
        final Map<Integer, Press> held = new HashMap<>();

        final Map<Integer, Instant> early = new HashMap<>();

        Session(PlayerAbilities saved) {
            this.saved = saved;
            ownedNow = owned();
        }

        boolean owns(String abilityId) {
            return saved.granted().contains(abilityId)
                    || sourced.values().stream().anyMatch(ids -> ids.contains(abilityId));
        }

        Set<String> owned() {
            Set<String> all = new HashSet<>(saved.granted());
            sourced.values().forEach(all::addAll);
            return all;
        }
    }

    public AbilityService(Tables tables, AbilityStore store, Energy energy, Clock clock) {
        abilities = new Entries<>(tables, "abilities", "Abilities");
        combos = new Entries<>(tables, "combos", "Combos");
        this.store = store;
        this.energy = energy;
        this.clock = clock;
    }

    /** Leaves this very ability off the lists of players who do not own it; a replacement of its id is listed. */
    void listOnlyWhenOwned(Ability ability) {
        unlisted.add(ability);
    }

    @Override
    public Subscription register(String modId, int priority, Ability ability) {
        return abilities.put(modId, priority, Guard.notNull(ability, "ability").id(), ability);
    }

    /**
     * @param inventory what players carry, for the abilities that cost items and for scrolls
     */
    public void inventory(PlayerItems inventory) {
        this.inventory = inventory;
    }

    /**
     * @param names the groups an admin turned off, each {@code category} or {@code category/group}; asked every time
     */
    public void turnedOff(
            java.util.function.Supplier<List<String>> names,
            java.util.function.Function<List<String>, Result<Void>> save) {
        off = names;
        saveOff = save;
    }

    @Override
    public List<AbilityGroup> groups() {
        Map<String, List<String>> groups = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Ability ability : registered()) {
            String category = ability.category();
            groups.computeIfAbsent(category, name -> new ArrayList<>()).add(ability.id());
            if (!ability.group().isEmpty()) {
                groups.computeIfAbsent(category + "/" + ability.group(), name -> new ArrayList<>())
                        .add(ability.id());
            }
        }
        List<String> turnedOff = off.get();
        turnedOff.forEach(name -> groups.computeIfAbsent(name, unknown -> new ArrayList<>()));
        return groups.entrySet().stream()
                .map(group -> new AbilityGroup(
                        group.getKey(), List.copyOf(group.getValue()), covers(turnedOff, group.getKey())))
                .toList();
    }

    // shortcut: two changes at the same instant can lose one; lock here if mods start switching groups.
    @Override
    public Result<Void> setGroupOff(String name, boolean turnOff) {
        String wanted = name == null ? "" : name.trim();
        if (wanted.isEmpty()) {
            return Result.failure(Error.validation(
                    "Ability.NoGroup", Text.key("helixcore.refusal.ability_group_name", "Enter a group name.")));
        }
        List<String> next = new ArrayList<>(off.get());
        boolean listed = next.stream().anyMatch(wanted::equalsIgnoreCase);
        if (turnOff == listed) {
            return Result.success();
        }
        if (turnOff) {
            next.add(groups().stream()
                    .map(AbilityGroup::name)
                    .filter(wanted::equalsIgnoreCase)
                    .findFirst()
                    .orElse(wanted));
        } else {
            next.removeIf(wanted::equalsIgnoreCase);
        }
        return saveOff.apply(List.copyOf(next));
    }

    @Override
    public boolean isOff(String abilityId) {
        return find(abilityId).map(this::isOff).orElse(false);
    }

    // A name covers itself, and a category covers its groups.
    private static boolean covers(List<String> names, String group) {
        return names.stream()
                .anyMatch(name ->
                        group.equalsIgnoreCase(name) || group.regionMatches(true, 0, name + "/", 0, name.length() + 1));
    }

    /** Switches off, for everyone in memory, the toggles whose group is off; call when the list changes. */
    public void groupsChanged() {
        sessions.keySet().forEach(this::switchOffGroups);
    }

    /** As {@link #groupsChanged}, for one player; call when they join. */
    public void switchOffGroups(PlayerId player) {
        for (String id : session(player).saved.instances().keySet()) {
            Ability ability = abilities.get(id);
            if (ability == null || !of(player).instance(id).toggled() || !isOff(ability)) {
                continue;
            }
            onSession(player, (session, after) -> {
                AbilityInstance instance = session.saved.instance(id);
                if (instance.toggled()) {
                    AbilityUse off = AbilityRules.use(ability, instance, 0, clock.instant())
                            .value();
                    change(player, session, session.saved.withInstance(id, off.instance()), after);
                    after.add(() -> ability.onUse(player, off));
                }
                return true;
            });
        }
    }

    /**
     * Makes an item a scroll: reading it uses an ability once, whether or not the reader has the ability, and
     * uses the scroll up. It costs no energy and starts no cooldown.
     *
     * @param itemId the game's id of the item
     * @param abilityId the ability it holds
     */
    public void scroll(String itemId, String abilityId) {
        scrolls.put(itemId.toLowerCase(java.util.Locale.ROOT), abilityId);
    }

    /**
     * Reads the scroll a player holds.
     *
     * @return the ability it held, or {@code Scrolls.None} if they hold no scroll
     */
    @Override
    public Result<Ability> read(PlayerId player) {
        String held = inventory.held(player).orElse("");
        String abilityId = scrolls.get(held.toLowerCase(java.util.Locale.ROOT));
        Ability ability = abilityId == null ? null : abilities.get(abilityId);
        if (ability != null && isOff(ability)) {
            return Result.failure(Error.forbidden("Ability.Refused", Refusals.said(player, OFF)));
        }
        if (ability == null || !inventory.take(player, held, 1)) {
            return Result.failure(Error.notFound(
                    "Scrolls.None", Text.key("helixcore.refusal.scroll_none", "You are holding no scroll.")));
        }
        AbilityUse use =
                new AbilityUse(of(player).instance(ability.id()), AbilityUse.Kind.PRESSED, Optional.empty(), 0, 0);
        if (ability instanceof ScriptedAbility) {
            Purchase.during(
                    () -> LostRefund.giveBack(
                            inventory, player, List.of(new ItemCost(held, 1)), "the scroll of " + ability.id(), log),
                    () -> signal(player, "scroll:" + ability.id()),
                    () -> ability.onUse(player, use));
        } else {
            ability.onUse(player, use);
            signal(player, "scroll:" + ability.id());
        }
        return Result.success(ability);
    }

    /**
     * Uses the ability whose incantation a player said, if they said one.
     *
     * @param said what the player wrote in chat
     * @return the use, or empty if the words are no incantation
     */
    public Optional<Result<AbilityUse>> say(PlayerId player, String said) {
        String words = said == null ? "" : spoken(said);
        return words.isEmpty()
                ? Optional.empty()
                : abilities.values().stream()
                        .filter(ability -> words.equals(spoken(ability.incantation())))
                        .findFirst()
                        .map(ability -> use(player, ability.id()));
    }

    // Capitals, punctuation and extra spaces do not matter in a spoken spell.
    static String spoken(String words) {
        return words.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim();
    }

    @Override
    public Optional<Ability> find(String abilityId) {
        return Optional.ofNullable(abilityId == null ? null : abilities.get(abilityId));
    }

    @Override
    public Subscription register(String modId, int priority, Combo combo) {
        return combos.put(modId, priority, Guard.notNull(combo, "combo").id(), combo);
    }

    private volatile Consumer<String> log = message -> {};

    /**
     * @param log where energy taken for a use that did not happen is noted
     */
    public void log(Consumer<String> log) {
        this.log = log;
    }

    @Override
    public Result<Ability> grant(PlayerId player, String abilityId) {
        return known(abilityId)
                .flatMap(ability -> onSession(player, (session, after) -> {
                            change(player, session, session.saved.withGranted(ability.id()), after);
                            return Result.success(ability);
                        })
                        .orElseGet(() -> Result.failure(leftMeanwhile(ability.id()))));
    }

    @Override
    public void revoke(PlayerId player, String abilityId) {
        var done = onSession(player, (session, after) -> {
            if (session.saved.granted().contains(abilityId)) {
                Set<String> before = session.owned();
                session.saved = session.saved.withGrant(abilityId, false);
                lose(player, session, before, after);
            }
            return true;
        });
        if (done.isEmpty()) {
            log.accept(leftMeanwhile("The revoke of " + abilityId).description() + " " + player.value());
        }
    }

    /**
     * Replaces the abilities one source gives a player. Abilities the player no longer has from any source leave
     * their slots and, if they are toggles that are on, turn off. Not saved: the source calls this again when the
     * player comes back.
     *
     * @param player the player
     * @param source who gives them, for example {@code genes}
     * @param abilityIds the abilities the source gives now; unknown ids are kept and work once registered
     */
    public void setSource(PlayerId player, String source, Set<String> abilityIds) {
        var done = onSession(player, (session, after) -> {
            Set<String> before = session.owned();
            if (abilityIds.isEmpty()) {
                session.sourced.remove(source);
            } else {
                session.sourced.put(source, Set.copyOf(abilityIds));
            }
            lose(player, session, before, after);
            return true;
        });
        if (done.isEmpty()) {
            log.accept(leftMeanwhile("What " + source + " gives").description() + " " + player.value());
        }
    }

    @Override
    public Result<AbilityUse> use(PlayerId player, String abilityId) {
        // The inventory is asked outside the session lock: asking waits for the player's world, and that world
        // may be waiting for this session.
        Result<Ability> known = known(abilityId);
        if (!known.isSuccess()) {
            return Result.failure(known.error());
        }
        Ability priced = known.value();
        Rules rules;
        try {
            rules = rules(player, priced, of(player).instance(priced.id()));
        } catch (RuntimeException | LinkageError e) {
            log.accept(priced.id() + " could not be read while " + player.value() + " used it: " + e.getMessage());
            return Result.failure(Error.conflict(
                    "Ability.Failed",
                    Text.key("helixcore.refusal.ability_failed", "{name} failed.")
                            .with("name", priced.id())));
        }
        // Only to say early what is missing; whether this press pays is decided under the session's lock.
        if (!rules.items().isEmpty() && !rules.seen().toggled()) {
            for (ItemCost item : rules.items()) {
                if (inventory.count(player, item.itemId()) < item.count()) {
                    Session session = session(player);
                    synchronized (session) {
                        session.breakCombo();
                        session.charging.remove(priced.id());
                    }
                    listeners.forEach(listener -> listener.accept(player));
                    return Result.failure(Error.conflict(
                            "Ability.MissingItems",
                            Text.key("helixcore.refusal.ability_needs_items", "{name} needs {count} {item}.")
                                    .with("name", rules.name(), "count", item.count(), "item", item.itemId())));
                }
            }
        }
        return spend(player, priced, rules);
    }

    /**
     * What another mod's ability says about itself, read once before the session's lock: its getters are that
     * mod's code.
     *
     * @param seen the instance the cooldown was asked for
     */
    private record Rules(
            AbilityInstance seen,
            String name,
            String category,
            Optional<Cost> cost,
            Charge charge,
            List<ItemCost> items,
            Duration cooldown,
            int dailyUses,
            double maxMastery) {}

    private static Rules rules(PlayerId player, Ability ability, AbilityInstance seen) {
        return new Rules(
                seen,
                Refusals.said(player, ability.nameText()),
                ability.category(),
                ability.cost(),
                ability.activation() == Activation.CHARGE ? ability.charge() : null,
                List.copyOf(ability.items()),
                ability.cooldown(seen),
                ability.dailyUses(),
                ability.maxMastery());
    }

    private Result<AbilityUse> spend(PlayerId player, Ability ability, Rules rules) {
        Session session = session(player);
        boolean on;
        synchronized (session) {
            if (!session.owns(ability.id())) {
                return Result.failure(notOwned(ability));
            }
            if (session.paying) {
                return Result.failure(Error.conflict(
                        "Ability.Busy",
                        Text.key("helixcore.refusal.ability_busy", "Your last ability is still being used.")));
            }
            on = session.saved.instance(ability.id()).toggled();
        }
        // Other mods' checks and the traits are asked with no lock held: they may want another service's lock.
        double haste = haste(player, rules.category());
        if (!on) {
            Optional<String> reason = refusal(player, ability);
            if (reason.isPresent()) {
                synchronized (session) {
                    session.breakCombo();
                    session.charging.remove(ability.id());
                }
                return Result.failure(Error.forbidden("Ability.Refused", reason.get()));
            }
        }
        Instant now;
        Function<AbilityInstance, Result<AbilityUse>> attempt;
        Cost due;
        List<ItemCost> items;
        List<Runnable> after = new ArrayList<>();
        try {
            synchronized (session) {
                // Left while the checks ran: what this session holds is old and must not be saved.
                if (sessions.get(player) != session) {
                    return Result.failure(Error.conflict(
                            "Ability.Interrupted",
                            Text.key("helixcore.refusal.ability_interrupted", "{name} was interrupted.")
                                    .with("name", rules.name())));
                }
                if (!session.owns(ability.id())) {
                    return Result.failure(notOwned(ability));
                }
                if (session.paying) {
                    return Result.failure(Error.conflict(
                            "Ability.Busy",
                            Text.key("helixcore.refusal.ability_busy", "Your last ability is still being used.")));
                }
                // Seen as switching off, so nothing was checked: it must not switch on instead.
                if (on && !session.saved.instance(ability.id()).toggled()) {
                    return Result.failure(Error.conflict(
                            "Ability.Interrupted",
                            Text.key("helixcore.refusal.ability_interrupted", "{name} was interrupted.")
                                    .with("name", rules.name())));
                }
                AbilityInstance current = session.saved.instance(ability.id());
                // The cooldown was asked for another mode or mastery.
                if (current.mastery() != rules.seen().mastery()
                        || !java.util.Objects.equals(
                                current.mode(), rules.seen().mode())) {
                    return Result.failure(Error.conflict(
                            "Ability.Interrupted",
                            Text.key("helixcore.refusal.ability_interrupted", "{name} was interrupted.")
                                    .with("name", rules.name())));
                }
                now = clock.instant();
                Optional<Cost> cost = rules.cost();
                boolean charges = ability.activation() == Activation.CHARGE;
                double charged = 0;
                int tier = 0;
                if (charges) {
                    AbilityInstance before = session.saved.instance(ability.id());
                    Instant since = session.charging.remove(ability.id());
                    if (since == null) {
                        if (now.isBefore(before.cooldownUntil())) {
                            session.breakCombo();
                            return Result.failure(Error.conflict(
                                    "Ability.OnCooldown",
                                    Text.key("helixcore.refusal.ability_cooldown", "{name} is on cooldown.")
                                            .with("name", ability.id())));
                        }
                        // The first press only starts the charge: nothing is spent and nothing counts as used yet.
                        session.charging.put(ability.id(), now);
                        AbilityUse started = new AbilityUse(before, AbilityUse.Kind.CHARGING, Optional.empty());
                        after.add(() -> changed(player));
                        after.add(() -> ability.onUse(player, started));
                        return Result.success(started);
                    }
                    Charge charge = rules.charge();
                    charged = Duration.between(since, now).toMillis() / 1000.0;
                    String failed = charge.cancelAfter() > 0 && charged > charge.cancelAfter()
                            ? "Ability.ChargeLost"
                            : charged < charge.fizzleBefore() ? "Ability.ChargeTooShort" : null;
                    if (failed != null) {
                        session.breakCombo();
                        after.add(() -> changed(player));
                        return Result.failure(Error.conflict(
                                failed,
                                (failed.endsWith("Lost")
                                                ? Text.key("helixcore.refusal.charge_lost", "{name} was held too long.")
                                                : Text.key(
                                                        "helixcore.refusal.charge_short",
                                                        "{name} was let go too soon."))
                                        .with("name", rules.name())));
                    }
                    tier = charge.tier(charged);
                    double times = charge.tiers().get(tier).costTimes();
                    cost = cost.map(base -> new Cost(base.resource(), base.amount() * times));
                }
                attempt = priced(ability, rules, now, cost, charges, charged, tier);
                Result<AbilityUse> result = attempt.apply(session.saved.instance(ability.id()));
                if (!result.isSuccess()) {
                    // A refused press is not an input, so it cannot complete or continue a combo.
                    session.breakCombo();
                    if (charges) {
                        after.add(() -> changed(player));
                    }
                    return result;
                }
                items = session.saved.instance(ability.id()).toggled() ? List.of() : rules.items();
                if (result.value().spent().isEmpty() && items.isEmpty()) {
                    return used(player, session, ability, result.value(), now, haste, after, List.of());
                }
                due = result.value().spent().orElse(null);
                session.paying = true;
            }
        } finally {
            all(after);
        }
        // Without the lock: the charge waits for the player's world, and that world may want this session.
        boolean paid = false;
        boolean taken = false;
        boolean answered = false;
        try {
            paid = due == null || energy.spend(player, due.resource(), due.amount());
            taken = paid && (items.isEmpty() || inventory.takeAll(player, items));
            answered = true;
        } finally {
            if (!answered) {
                synchronized (session) {
                    session.paying = false;
                }
                if (paid) {
                    giveBack(player, ability, due, List.of());
                }
            }
        }
        List<Runnable> later = new ArrayList<>();
        boolean happened = false;
        try {
            synchronized (session) {
                session.paying = false;
                if (!paid) {
                    // The charge itself decides: there is no asking first, which could be out of date.
                    session.breakCombo();
                    later.add(() -> changed(player));
                    return Result.failure(Error.conflict(
                            "Ability.NotEnoughEnergy",
                            Text.key("helixcore.refusal.ability_needs_energy", "{name} needs {amount} {resource}.")
                                    .with("name", ability.id(), "amount", due.amount(), "resource", due.resource())));
                }
                if (!taken) {
                    session.breakCombo();
                    later.add(() -> changed(player));
                }
                // Read again: what changed meanwhile, such as the mode, is kept.
                if (taken && sessions.get(player) == session && session.owns(ability.id())) {
                    Result<AbilityUse> result = attempt.apply(session.saved.instance(ability.id()));
                    if (result.isSuccess()) {
                        // From here on the price stays: nobody can say how far a use that fails got.
                        happened = true;
                        return used(player, session, ability, result.value(), now, haste, later, items);
                    }
                }
            }
        } finally {
            try {
                all(later);
            } finally {
                if (paid && !happened) {
                    giveBack(player, ability, due, taken ? items : List.of());
                }
            }
        }
        if (!taken) {
            return Result.failure(Error.conflict(
                    "Ability.MissingItems",
                    Text.key("helixcore.refusal.ability_items_gone", "{name} needs items you no longer have.")
                            .with("name", rules.name())));
        }
        return Result.failure(Error.conflict(
                "Ability.Interrupted",
                Text.key("helixcore.refusal.ability_interrupted", "{name} was interrupted.")
                        .with("name", rules.name())));
    }

    // For a use that was paid and did not happen.
    private void giveBack(PlayerId player, Ability ability, Cost due, List<ItemCost> items) {
        if (due != null && LostRefund.giveBack(energy, player, due.resource(), due.amount(), ability.id(), log)) {
            log.accept(player.value() + " paid " + due.amount() + " " + due.resource() + " for " + ability.id()
                    + ", which could not be used after all; it was given back.");
        }
        LostRefund.giveBack(inventory, player, items, ability.id(), log);
    }

    // For a use whose actions turned out to do nothing.
    private void refund(
            PlayerId player,
            Session session,
            Ability ability,
            Cost due,
            List<ItemCost> items,
            AbilityInstance before,
            AbilityInstance written) {
        List<Runnable> after = new ArrayList<>();
        synchronized (session) {
            // The cooldown and the toggle go back only if nothing has touched them since.
            if (sessions.get(player) == session
                    && session.owns(ability.id())
                    && session.saved.instance(ability.id()).equals(written)) {
                change(player, session, session.saved.withInstance(ability.id(), before), after);
            }
        }
        all(after);
        giveBack(player, ability, due, items);
    }

    // What this press does to an instance. Energy is left to the charge.
    private static Function<AbilityInstance, Result<AbilityUse>> priced(
            Ability ability, Rules rules, Instant now, Optional<Cost> cost, boolean charges, double charged, int tier) {
        return instance -> {
            Result<AbilityUse> result = AbilityRules.use(
                    ability.id(),
                    ability.activation(),
                    instance,
                    Double.MAX_VALUE,
                    now,
                    cost,
                    rules.cooldown(),
                    rules.dailyUses(),
                    rules.maxMastery());
            return charges && result.isSuccess()
                    ? Result.success(new AbilityUse(
                            result.value().instance(),
                            AbilityUse.Kind.RELEASED,
                            result.value().spent(),
                            charged,
                            tier))
                    : result;
        };
    }

    // With the session's lock held.
    private Result<AbilityUse> used(
            PlayerId player,
            Session session,
            Ability ability,
            AbilityUse use,
            Instant now,
            double haste,
            List<Runnable> after,
            List<ItemCost> items) {
        AbilityInstance before = session.saved.instance(ability.id());
        AbilityInstance written = hastened(use.instance(), now, haste);
        change(player, session, session.saved.withInstance(ability.id(), written), after);
        session.lastUsed = ability.id();
        InputRecord input = new InputRecord(ability.id(), now);
        Runnable onUse = () -> {
            try {
                ability.onUse(player, use);
            } catch (RuntimeException | LinkageError e) {
                // Its cost stays paid: part of the effect may already have happened.
                log.accept(ability.id() + " failed while " + player.value() + " used it: " + e.getMessage());
            }
        };
        if (use.kind() == AbilityUse.Kind.TOGGLED_OFF) {
            after.add(onUse);
        } else {
            Runnable counted = () -> signal(player, "ability:" + ability.id());
            // Only a scripted ability is known to give nothing but its actions, so only its price can come back.
            if (ability instanceof ScriptedAbility) {
                session.unsettled.add(input);
                after.add(() -> Purchase.during(
                        () -> {
                            takeBack(session, input);
                            refund(player, session, ability, use.spent().orElse(null), items, before, written);
                        },
                        () -> {
                            counted.run();
                            synchronized (session) {
                                session.unsettled.remove(input);
                            }
                            payCombos(player, session);
                        },
                        onUse));
            } else {
                after.add(onUse);
                after.add(counted);
            }
            combo(player, session, input, after);
        }
        return Result.success(use);
    }

    @Override
    public Optional<String> lastUsed(PlayerId player) {
        return Optional.ofNullable(session(player).lastUsed);
    }

    @Override
    public Optional<String> locked(PlayerId player, String abilityId) {
        Ability ability = abilityId == null ? null : abilities.get(abilityId);
        if (ability == null) {
            return Optional.empty();
        }
        return locked(player, ability, of(player).instance(ability.id()));
    }

    /**
     * The abilities a player has and could use, now or once a cooldown ends. What they cost in energy is not asked.
     * Never waits for an ability that is being used, so a world's thread may ask about a player in that world.
     *
     * @param wanted which abilities matter; asked first
     */
    public List<Ability> usable(PlayerId player, java.util.function.Predicate<Ability> wanted) {
        Session session = session(player);
        return session.ownedNow.stream()
                .map(abilities::get)
                .filter(java.util.Objects::nonNull)
                .filter(wanted)
                .filter(ability -> {
                    AbilityInstance instance = session.saved.instance(ability.id());
                    return locked(player, ability, instance).isEmpty()
                            && (instance.toggled()
                                    || ability.items().stream()
                                            .allMatch(item -> inventory.count(player, item.itemId()) >= item.count()));
                })
                .toList();
    }

    private Optional<String> locked(PlayerId player, Ability ability, AbilityInstance instance) {
        if (instance.toggled()) {
            return Optional.empty();
        }
        Optional<String> refused = refusal(player, ability);
        if (refused.isPresent()) {
            return refused;
        }
        long day = Math.floorDiv(clock.instant().getEpochSecond(), 86_400L);
        return ability.dailyUses() > 0 && instance.usesOn(day) >= ability.dailyUses()
                ? Optional.of(Refusals.said(
                        player,
                        Text.key("helixcore.answer.used_today", "Used {times} time(s) today")
                                .with("times", ability.dailyUses())))
                : Optional.empty();
    }

    // Why it may not start now: its group is off, or a check says so.
    private Optional<String> refusal(PlayerId player, Ability ability) {
        if (isOff(ability)) {
            return Optional.of(Refusals.said(player, OFF));
        }
        for (BiFunction<PlayerId, Ability, Optional<String>> check : checks) {
            Optional<String> reason = check.apply(player, ability);
            if (reason.isPresent()) {
                return reason;
            }
        }
        return Optional.empty();
    }

    private boolean isOff(Ability ability) {
        String category = ability.category();
        return covers(off.get(), ability.group().isEmpty() ? category : category + "/" + ability.group());
    }

    @Override
    public Optional<Duration> charging(PlayerId player, String abilityId) {
        Session session = session(player);
        synchronized (session) {
            Instant since = session.charging.get(abilityId);
            return since == null ? Optional.empty() : Optional.of(Duration.between(since, clock.instant()));
        }
    }

    @Override
    public String mode(PlayerId player, String abilityId) {
        Ability ability = abilityId == null ? null : abilities.get(abilityId);
        return ability == null ? "" : ability.mode(of(player).instance(ability.id()));
    }

    @Override
    public Result<String> nextMode(PlayerId player, String abilityId) {
        return known(abilityId).flatMap(ability -> {
            Session session = session(player);
            List<String> modes;
            String name;
            try {
                modes = List.copyOf(ability.modes());
                name = Refusals.said(player, ability.nameText());
            } catch (RuntimeException | LinkageError e) {
                log.accept(ability.id() + " could not be read: " + e.getMessage());
                return Result.failure(Error.conflict(
                        "Ability.Failed",
                        Text.key("helixcore.refusal.ability_failed", "{name} failed.")
                                .with("name", ability.id())));
            }
            List<Runnable> after = new ArrayList<>();
            try {
                synchronized (session) {
                    // Left while the ability was asked: what this session holds is old and must not be saved.
                    if (sessions.get(player) != session) {
                        return Result.failure(Error.conflict(
                                "Ability.Interrupted",
                                Text.key("helixcore.refusal.ability_interrupted", "{name} was interrupted.")
                                        .with("name", name)));
                    }
                    if (!session.owns(ability.id())) {
                        return Result.failure(notOwned(ability));
                    }
                    if (modes.isEmpty()) {
                        return Result.failure(Error.conflict(
                                "Ability.NoModes",
                                Text.key("helixcore.refusal.ability_one_mode", "{name} has only one mode.")
                                        .with("name", name)));
                    }
                    AbilityInstance instance = session.saved.instance(ability.id());
                    // A mode the ability no longer has counts as its first.
                    int at = Math.max(0, modes.indexOf(instance.mode()));
                    String next = modes.get((at + 1) % modes.size());
                    change(player, session, session.saved.withInstance(ability.id(), instance.withMode(next)), after);
                    return Result.success(next);
                }
            } finally {
                all(after);
            }
        });
    }

    @Override
    public void beforeUse(BiFunction<PlayerId, Ability, Optional<String>> check) {
        checks.add(Guard.notNull(check, "check"));
    }

    @Override
    public Result<Ability> setSlot(PlayerId player, int slot, String abilityId) {
        if (slot < 1 || slot > SLOTS) {
            return Result.failure(Error.validation(
                    "Ability.NoSuchSlot",
                    Text.key("helixcore.refusal.ability_slots", "Slots go from 1 to {slots}.")
                            .with("slots", SLOTS)));
        }
        return known(abilityId)
                .flatMap(ability -> onSession(player, (session, after) -> {
                            if (!session.owns(ability.id())) {
                                return Result.<Ability>failure(notOwned(ability));
                            }
                            change(player, session, session.saved.withSlot(slot, ability.id()), after);
                            return Result.success(ability);
                        })
                        .orElseGet(() -> Result.failure(leftMeanwhile(ability.id()))));
    }

    @Override
    public Result<AbilityUse> useSlot(PlayerId player, int slot) {
        String abilityId = of(player).slots().get(slot);
        return abilityId == null
                ? Result.failure(Error.notFound(
                        "Ability.EmptySlot",
                        Text.key("helixcore.refusal.ability_slot_empty", "Slot {slot} is empty.")
                                .with("slot", slot)))
                : use(player, abilityId);
    }

    /** A slot key held at least this long fires when it is let go; sooner is a tap. */
    private static final Duration TAP = Duration.ofMillis(300);

    // One press of a slot key, until the key is let go. Guarded by the session.
    private static final class Press {
        final Instant at;
        // Set only if this press started a charge.
        String ability;
        Instant charge;
        boolean done;
        Instant released;
        boolean cancelled;
        // Its release overtook it, so how long the key was down is not known.
        boolean overtaken;

        Press(Instant at) {
            this.at = at;
        }
    }

    /** {@link #useSlot} for a key that may be held: {@link #releaseSlot} is told when it is let go. */
    public Result<AbilityUse> pressSlot(PlayerId player, int slot) {
        Session session = session(player);
        Press press = new Press(clock.instant());
        synchronized (session) {
            // Let go before the press got here: whatever it starts is dropped at once.
            Instant early = session.early.remove(slot);
            if (early != null && Duration.between(early, press.at).compareTo(TAP) < 0) {
                press.released = early;
                press.cancelled = true;
                press.overtaken = true;
            }
            session.held.put(slot, press);
        }
        String abilityId = of(player).slots().get(slot);
        Result<AbilityUse> result = useSlot(player, slot);
        boolean over;
        synchronized (session) {
            press.done = true;
            if (result.isSuccess() && result.value().kind() == AbilityUse.Kind.CHARGING) {
                press.ability = abilityId;
                press.charge = session.charging.get(abilityId);
            }
            over = press.released != null && session.held.remove(slot, press);
        }
        return over ? letGo(player, session, press).orElse(result) : result;
    }

    /**
     * @param cancelled whether the game broke the hold off, such as by a slot change or an opened screen
     * @return what firing the charge did; empty if letting go fired nothing
     */
    public Optional<Result<AbilityUse>> releaseSlot(PlayerId player, int slot, boolean cancelled) {
        Session session = sessions.get(player);
        if (session == null) {
            return Optional.empty();
        }
        Press press;
        synchronized (session) {
            press = session.held.get(slot);
            if (press == null) {
                session.early.put(slot, clock.instant());
                return Optional.empty();
            }
            press.released = clock.instant();
            press.cancelled = cancelled;
            // Still being used: the press sees to it when it is back.
            if (!press.done) {
                return Optional.empty();
            }
            session.held.remove(slot);
        }
        return letGo(player, session, press);
    }

    private Optional<Result<AbilityUse>> letGo(PlayerId player, Session session, Press press) {
        // A tap keeps its charge for the second press, also when something broke it off.
        if (!press.overtaken && Duration.between(press.at, press.released).compareTo(TAP) < 0) {
            return Optional.empty();
        }
        synchronized (session) {
            // Only the charge this press started: one fired or dropped since is not started again.
            if (press.charge == null || !press.charge.equals(session.charging.get(press.ability))) {
                return Optional.empty();
            }
            if (press.cancelled) {
                session.charging.remove(press.ability);
            }
        }
        if (press.cancelled) {
            changed(player);
            return Optional.empty();
        }
        return Optional.of(use(player, press.ability));
    }

    /** Drops every charge of a player, free: nothing was spent yet. */
    public void dropCharges(PlayerId player) {
        Session session = sessions.get(player);
        if (session == null) {
            return;
        }
        boolean dropped;
        synchronized (session) {
            dropped = !session.charging.isEmpty();
            session.charging.clear();
        }
        if (dropped) {
            changed(player);
        }
    }

    @Override
    public PlayerAbilities of(PlayerId player) {
        Session session = session(player);
        synchronized (session) {
            return new PlayerAbilities(session.owned(), session.saved.instances(), session.saved.slots());
        }
    }

    /**
     * @param listener called with the player after every change to their abilities, on the thread that made it
     */
    public void onChange(Consumer<PlayerId> listener) {
        listeners.add(listener);
    }

    /**
     * @param listener called with the player and {@code ability:<id>} after an ability was used (not when a
     *     toggle turns off) and {@code combo:<id>} after a combo was completed
     */
    public void onSignal(BiConsumer<PlayerId, String> listener) {
        signals.add(listener);
    }

    private void signal(PlayerId player, String name) {
        all(signals.stream()
                .<Runnable>map(listener -> () -> listener.accept(player, name))
                .toList());
    }

    @Override
    public Optional<ComboMatcher.Progress> comboProgress(PlayerId player) {
        Session session = session(player);
        synchronized (session) {
            if (session.inputs.isEmpty()) {
                return Optional.empty();
            }
            List<Combo> possible = combos.values().stream()
                    .filter(combo -> combo.steps().stream().allMatch(step -> session.owns(step.input())))
                    .sorted((a, b) -> a.id().compareTo(b.id()))
                    .toList();
            return ComboMatcher.progress(session.inputs, possible, clock.instant());
        }
    }

    /** The trait that shortens the cooldowns of a category of abilities, from 0 to 0.9; the category follows. */
    public static final String HASTE = "helixcore:haste:";

    private volatile java.util.function.ToDoubleBiFunction<PlayerId, String> traits = (player, trait) -> 0;

    /** @param traits a player's value of a trait, for the cooldowns a trait shortens */
    public void traits(java.util.function.ToDoubleBiFunction<PlayerId, String> traits) {
        this.traits = traits;
    }

    // How much the player's haste shortens cooldowns in the ability's category.
    private double haste(PlayerId player, String category) {
        String trait = HASTE + category.toLowerCase(java.util.Locale.ROOT);
        return Math.max(0, Math.min(0.9, traits.applyAsDouble(player, trait)));
    }

    private static AbilityInstance hastened(AbilityInstance instance, Instant now, double haste) {
        if (haste == 0 || !instance.cooldownUntil().isAfter(now)) {
            return instance;
        }
        long left = Duration.between(now, instance.cooldownUntil()).toMillis();
        return new AbilityInstance(
                instance.mastery(),
                now.plusMillis((long) (left * (1 - haste))),
                instance.toggled(),
                instance.mode(),
                instance.usesDay(),
                instance.uses());
    }

    /**
     * Keeps the player's slots under one name and brings back those kept under another: each form has its own.
     *
     * @param from the form they leave; empty for none
     * @param to the form they enter; empty for none
     */
    public void loadout(PlayerId player, String from, String to) {
        var done = onSession(player, (session, after) -> {
            change(player, session, session.saved.withLoadout(from, to), after);
            return true;
        });
        if (done.isEmpty()) {
            log.accept(leftMeanwhile("Changing the slots").description() + " " + player.value());
        }
    }

    /**
     * @return whether a player has an ability now, granted to them or given by any source
     */
    public boolean owns(PlayerId player, String abilityId) {
        Session session = session(player);
        synchronized (session) {
            return session.owns(abilityId);
        }
    }

    @Override
    public void switchOff(PlayerId player, String abilityId) {
        var done = onSession(player, (session, after) -> {
            AbilityInstance old = session.saved.instance(abilityId);
            if (old.toggled()) {
                change(
                        player,
                        session,
                        session.saved.withInstance(
                                abilityId,
                                new AbilityInstance(
                                        old.mastery(),
                                        old.cooldownUntil(),
                                        false,
                                        old.mode(),
                                        old.usesDay(),
                                        old.uses())),
                        after);
            }
            return true;
        });
        if (done.isEmpty()) {
            log.accept(leftMeanwhile("Switching off " + abilityId).description() + " " + player.value());
        }
    }

    /** Ends every cooldown and daily count of a player's abilities, for testing. */
    @Override
    public void refresh(PlayerId player) {
        var done = onSession(player, (session, after) -> {
            PlayerAbilities next = session.saved;
            for (Map.Entry<String, AbilityInstance> entry :
                    session.saved.instances().entrySet()) {
                AbilityInstance old = entry.getValue();
                next = next.withInstance(
                        entry.getKey(),
                        new AbilityInstance(old.mastery(), Instant.MIN, old.toggled(), old.mode(), 0, 0));
            }
            change(player, session, next, after);
            return true;
        });
        if (done.isEmpty()) {
            log.accept(leftMeanwhile("Ending the cooldowns").description() + " " + player.value());
        }
    }

    /** Drops what is kept in memory for a player who left; everything saved stays saved. */
    public void forget(PlayerId player) {
        Session session = sessions.get(player);
        if (session != null) {
            // Under its lock: whoever holds it may still save, and finds itself left once it asks again.
            synchronized (session) {
                sessions.remove(player, session);
            }
        }
    }

    @Override
    public List<Ability> listed(PlayerId player) {
        return registered().stream()
                .filter(ability -> !unlisted.contains(ability) || owns(player, ability.id()))
                .toList();
    }

    @Override
    public List<Ability> registered() {
        return abilities.values().stream()
                .sorted((a, b) -> a.id().compareTo(b.id()))
                .toList();
    }

    /** Cleans up after grants were taken away: {@code before} is what the player owned until now. */
    private void lose(PlayerId player, Session session, Set<String> before, List<Runnable> after) {
        PlayerAbilities next = session.saved;
        Map<Ability, AbilityUse> turnedOff = new HashMap<>();
        for (String id : before) {
            if (session.owns(id)) {
                continue;
            }
            next = next.withoutSlots(id);
            Ability ability = abilities.get(id);
            AbilityInstance instance = next.instance(id);
            if (instance.toggled() && ability != null) {
                AbilityUse off =
                        AbilityRules.use(ability, instance, 0, clock.instant()).value();
                next = next.withInstance(id, off.instance());
                turnedOff.put(ability, off);
            }
        }
        change(player, session, next, after);
        turnedOff.forEach((ability, off) -> after.add(() -> ability.onUse(player, off)));
    }

    private void combo(PlayerId player, Session session, InputRecord input, List<Runnable> after) {
        session.inputs = ComboMatcher.remember(session.inputs, input, REMEMBERED_INPUTS);
        List<Combo> possible = combos.values().stream()
                .filter(combo -> combo.steps().stream().allMatch(step -> session.owns(step.input())))
                .sorted((a, b) -> a.id().compareTo(b.id()))
                .toList();
        Optional<ComboMatch> match = ComboMatcher.match(session.inputs, possible);
        if (match.isEmpty()) {
            return;
        }
        List<InputRecord> all = session.inputs;
        List<InputRecord> steps =
                List.copyOf(all.subList(all.size() - match.get().combo().steps().size(), all.size()));
        List<InputRecord> used = new ArrayList<>();
        if (!ComboMatcher.extendable(match.get().combo(), possible)) {
            used.addAll(all);
            session.inputs = List.of();
        }
        session.waiting.add(new Waiting(match.get(), steps, used, session.broken));
        after.add(() -> payCombos(player, session));
    }

    // Without the session's lock. Pays each completed combo whose presses all have their price standing.
    private void payCombos(PlayerId player, Session session) {
        List<Runnable> due = new ArrayList<>();
        synchronized (session) {
            for (var left = session.waiting.iterator(); left.hasNext(); ) {
                Waiting one = left.next();
                if (one.steps().stream().noneMatch(session.unsettled::contains)) {
                    left.remove();
                    ComboMatch match = one.match();
                    Ability result = abilities.get(match.combo().result());
                    due.add(() -> {
                        if (result != null && isOff(result)) {
                            return;
                        }
                        signal(player, "combo:" + match.combo().id());
                        if (result != null) {
                            result.onCombo(player, match);
                        }
                    });
                }
            }
        }
        all(due);
    }

    // A refunded press was never a step: it leaves the inputs, and a combo that counted on it is not paid.
    private void takeBack(Session session, InputRecord input) {
        synchronized (session) {
            session.unsettled.remove(input);
            List<InputRecord> inputs = new ArrayList<>(session.inputs);
            inputs.removeIf(other -> other == input);
            session.waiting.forEach(one -> one.used().removeIf(other -> other == input));
            for (var left = session.waiting.iterator(); left.hasNext(); ) {
                Waiting one = left.next();
                if (one.steps().stream().anyMatch(other -> other == input)) {
                    left.remove();
                    if (one.broken() == session.broken) {
                        inputs.addAll(
                                0,
                                one.used().stream()
                                        .filter(other -> other != input)
                                        .toList());
                    }
                }
            }
            session.inputs = List.copyOf(inputs.subList(Math.max(0, inputs.size() - REMEMBERED_INPUTS), inputs.size()));
        }
    }

    private static Error notOwned(Ability ability) {
        return Error.forbidden(
                "Ability.NotOwned",
                Text.key("helixcore.refusal.ability_not_owned", "You do not have the ability {name}.")
                        .with("name", ability.id()));
    }

    private Result<Ability> known(String abilityId) {
        Ability ability = abilityId == null ? null : abilities.get(abilityId);
        return ability != null
                ? Result.success(ability)
                : Result.failure(Error.notFound(
                        "Ability.Unknown",
                        Text.key("helixcore.refusal.ability_unknown", "There is no ability {name}.")
                                .with("name", abilityId)));
    }

    private Session session(PlayerId player) {
        return sessions.computeIfAbsent(Guard.notNull(player, "player"), id -> new Session(store.load(id)));
    }

    // A session that was left takes no change, so the one that replaced it is asked, once. Empty: nothing was done.
    private <T> Optional<T> onSession(PlayerId player, BiFunction<Session, List<Runnable>, T> work) {
        for (int attempt = 0; attempt < 2; attempt++) {
            Session session = session(player);
            List<Runnable> after = new ArrayList<>();
            try {
                synchronized (session) {
                    if (sessions.get(player) == session) {
                        return Optional.of(work.apply(session, after));
                    }
                }
            } finally {
                all(after);
            }
        }
        return Optional.empty();
    }

    private static Error leftMeanwhile(String what) {
        return Error.conflict(
                "Ability.Interrupted",
                Text.key("helixcore.refusal.ability_left", "{name} changed nothing: the player left meanwhile.")
                        .with("name", what));
    }

    // With the session's lock held. What is queued in `after` runs once it is let go: listeners, abilities and
    // signals reach other services and mods, and those may hold a lock of their own while asking for this one.
    private void change(PlayerId player, Session session, PlayerAbilities next, List<Runnable> after) {
        // Left meanwhile: what this session holds is old and must not be saved over the next one.
        if (sessions.get(player) != session) {
            return;
        }
        session.saved = next;
        session.ownedNow = session.owned();
        store.save(player, next);
        after.add(() -> changed(player));
    }

    private void changed(PlayerId player) {
        all(listeners.stream()
                .<Runnable>map(listener -> () -> listener.accept(player))
                .toList());
    }

    // One that fails costs none of the others; the first failure comes out at the end.
    private static void all(List<Runnable> work) {
        try (var _ = Later.hold()) {
            work.forEach(Later::run);
        }
    }
}
