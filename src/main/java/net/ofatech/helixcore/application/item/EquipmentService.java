package net.ofatech.helixcore.application.item;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ItemsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Departures;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.LostRefund;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.item.AccessorySlot;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.item.ItemPower;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.domain.ports.StateStore;

public final class EquipmentService implements ItemsApi {

    private static final String SOURCE = "items";

    private final PlayerItems items;
    private final StateStore<AccessorySlot.State> store;
    private final PowersApi powers;
    private final List<ItemPower> itemPowers = new CopyOnWriteArrayList<>();
    private final Entries<AccessorySlot> slots;
    private final Map<String, Set<String>> fits = new ConcurrentHashMap<>();
    private final Set<PlayerId> moving = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Map<PlayerId, AccessorySlot.State> states = new ConcurrentHashMap<>();
    // What could not be saved, kept until it can be, also for players who left: of those, only so many.
    private final Map<PlayerId, AccessorySlot.State> unsaved = new ConcurrentHashMap<>();
    private final Set<PlayerId> away = new java.util.LinkedHashSet<>();
    private static final int UNSAVED_AWAY = 100;
    /** What each online player carried at the last look, so powers are only set again when it changes. */
    private final Map<PlayerId, Carried> seen = new HashMap<>();
    // Players whose powers are set again at the next look although they carry the same.
    private final Set<PlayerId> stale = new HashSet<>();
    private final Departures departures = new Departures();

    private record Carried(Set<String> worn, Optional<String> held, Set<String> accessories) {}

    private final Entries<net.ofatech.helixcore.domain.model.item.ItemUpgrade> upgrades;
    private volatile StateStore<net.ofatech.helixcore.domain.model.item.ItemUpgrade.State> levels;
    private volatile net.ofatech.helixcore.domain.ports.Energy energy;

    /**
     * @param levels keeps each player's level with each item
     * @param energy pays for an upgrade
     */
    public void upgrades(
            StateStore<net.ofatech.helixcore.domain.model.item.ItemUpgrade.State> levels,
            net.ofatech.helixcore.domain.ports.Energy energy) {
        this.levels = levels;
        this.energy = energy;
    }

    @Override
    public Subscription register(
            String modId, int priority, net.ofatech.helixcore.domain.model.item.ItemUpgrade upgrade) {
        return upgrades.put(modId, priority, upgrade.itemId(), upgrade);
    }

    /**
     * @return the player's level with an item; zero for one never upgraded
     */
    public int level(PlayerId player, String itemId) {
        return levels == null ? 0 : levels.load(player).levels().getOrDefault(itemId, 0);
    }

    /**
     * @return whether the item gives the player something just by carrying it, so it is worth keeping as creature
     *     gear; an item that only works in a slot does not count
     */
    public boolean givesSomethingWhenCarried(String itemId) {
        return itemPowers.stream()
                .anyMatch(power -> power.itemId().equals(itemId)
                        && (power.where() == ItemPower.Where.HELD || power.where() == ItemPower.Where.ANY));
    }

    /**
     * What this item gives a creature body while it is kept as gear: only the contributions of its power that work
     * on a creature body. The item must be carried ({@code HELD} or {@code ANY}), and each contribution must be one
     * that works on a creature body ({@link #worksOnCreatureBody}).
     */
    public List<Contribution> creatureGives(String itemId) {
        return itemPowers.stream()
                .filter(power -> power.itemId().equals(itemId)
                        && (power.where() == ItemPower.Where.HELD || power.where() == ItemPower.Where.ANY))
                .flatMap(power -> power.gives().stream())
                .filter(this::worksOnCreatureBody)
                .toList();
    }

    /**
     * ONE place: which contribution kinds work on a creature body, not only on a player. It follows what the
     * adapters actually apply to an NPC: HytaleTraitEffects applies max-health to the NPC's health stat, and
     * HytaleTraitSystems.Taken and Dealt judge invulnerability, fall immunity, resistance, reflect, guard, strength
     * and the bane/weakness prefixes on whoever holds the stats component - an NPC holds it too. Movement speed and
     * flight are players only. max-mana and max-stamina are left out: nothing here shows a creature body has those
     * stats. second-chance is left out: it heals, and gear must not heal or kill. Everything else (granted abilities,
     * energy, looks, trails, custom kinds) does not reach a creature body through these adapters. That is an open
     * question, not a decision made here.
     */
    public boolean worksOnCreatureBody(Contribution contribution) {
        if (!(contribution instanceof Contribution.TraitBonus bonus)) {
            return false;
        }
        String trait = bonus.traitId();
        return "helixcore:max-health".equals(trait)
                || "helixcore:invulnerable".equals(trait)
                || "helixcore:fall-immunity".equals(trait)
                || "helixcore:reflect".equals(trait)
                || "helixcore:guard".equals(trait)
                || "helixcore:pierce".equals(trait)
                || "helixcore:strength".equals(trait)
                || trait.startsWith("helixcore:resistance-")
                || trait.startsWith("helixcore:bane-")
                || trait.startsWith("helixcore:weakness-to-")
                || trait.startsWith("helixcore:weakness-item-");
    }

    /**
     * @return whether this item gives a creature body something while it is kept as gear, so it may be refused as
     *     gear otherwise
     */
    public boolean givesSomethingToACreature(String itemId) {
        return !creatureGives(itemId).isEmpty();
    }

    /**
     * Raises the player's level with the item in their hand by one, for its price.
     *
     * @return one line to tell the player
     */
    public String upgrade(PlayerId player) {
        Optional<String> held = items.held(player);
        var upgrade = held.map(upgrades::get).orElse(null);
        if (upgrade == null || levels == null || energy == null) {
            return Refusals.said(
                    player, Text.key("helixcore.answer.cannot_improve", "What you hold cannot be made better."));
        }
        String itemId = upgrade.itemId();
        // Asked and taken outside the lock: each waits for the player's world.
        int next = level(player, itemId) + 1;
        if (next > upgrade.levels()) {
            return Refusals.said(
                    player,
                    Text.key("helixcore.answer.best_already", "{item} is as good as it gets.")
                            .with("item", itemId));
        }
        if (upgrade.price().isPresent()
                && energy.available(player, upgrade.price().get().resource())
                        < upgrade.price().get().amount() * next) {
            return Refusals.said(
                    player,
                    Text.key("helixcore.answer.level_costs", "Level {level} costs {amount} {resource}.")
                            .with(
                                    "level",
                                    next,
                                    "amount",
                                    (long) (upgrade.price().get().amount() * next),
                                    "resource",
                                    upgrade.price().get().resource()));
        }
        for (var cost : upgrade.items()) {
            if (items.count(player, cost.itemId()) < cost.count() * next) {
                return Refusals.said(
                        player,
                        Text.key("helixcore.answer.level_needs", "Level {level} needs {count} {item}.")
                                .with("level", next, "count", cost.count() * next, "item", cost.itemId()));
            }
        }
        // Paid before the level is kept: a crash in between costs the price and never gives the level for free.
        var price = upgrade.price().orElse(null);
        double due = price == null ? 0 : price.amount() * next;
        if (price != null && !energy.spend(player, price.resource(), due)) {
            return Refusals.said(
                    player,
                    Text.key("helixcore.answer.level_costs", "Level {level} costs {amount} {resource}.")
                            .with("level", next, "amount", (long) due, "resource", price.resource()));
        }
        List<net.ofatech.helixcore.domain.model.ability.ItemCost> wanted = upgrade.items().stream()
                .map(cost ->
                        new net.ofatech.helixcore.domain.model.ability.ItemCost(cost.itemId(), cost.count() * next))
                .toList();
        boolean taken = false;
        boolean raced = false;
        boolean unsaved = false;
        boolean kept = false;
        try {
            taken = wanted.isEmpty() || items.takeAll(player, wanted);
            if (taken) {
                synchronized (this) {
                    // Two presses at once: only the first finds the level it counted from.
                    raced = level(player, itemId) != next - 1;
                    if (!raced) {
                        kept = levels.trySave(player, levels.load(player).with(itemId, next));
                        unsaved = !kept;
                        // What the item gives changed without the item changing: look again from nothing.
                        stale.add(player);
                    }
                }
            }
        } finally {
            if (!kept) {
                String paidFor = "level " + next + " of " + itemId;
                if (price != null) {
                    LostRefund.giveBack(energy, player, price.resource(), due, paidFor, log);
                }
                if (taken) {
                    LostRefund.giveBack(items, player, wanted, paidFor, log);
                }
            }
        }
        if (unsaved) {
            return Refusals.said(
                    player,
                    Text.key("helixcore.refusal.accessory_not_saved", "That could not be saved, so nothing was done."));
        }
        if (!kept) {
            return raced
                    ? Refusals.said(
                            player,
                            Text.key("helixcore.answer.being_worked", "{item} is being worked on.")
                                    .with("item", itemId))
                    : Refusals.said(
                            player,
                            Text.key(
                                            "helixcore.answer.items_not_taken",
                                            "The items for level {level} could not be taken.")
                                    .with("level", next));
        }
        refresh(player);
        return Refusals.said(
                player,
                Text.key("helixcore.answer.now_level", "{item} is now level {level}.")
                        .with("item", itemId, "level", next));
    }

    private volatile java.util.function.Consumer<String> log = line -> {};

    /** @param log where a payment that could not be given back is written */
    public void log(java.util.function.Consumer<String> log) {
        this.log = log;
    }

    public EquipmentService(Tables tables, PlayerItems items, StateStore<AccessorySlot.State> store, PowersApi powers) {
        slots = new Entries<>(tables, "accessory-slots", "Accessory slots");
        upgrades = new Entries<>(tables, "item-upgrades", "Item upgrades");
        this.items = items;
        this.store = store;
        this.powers = powers;
    }

    @Override
    public void register(ItemPower power) {
        itemPowers.add(Guard.notNull(power, "power"));
    }

    @Override
    public Subscription register(String modId, int priority, AccessorySlot slot) {
        return slots.put(modId, priority, Guard.notNull(slot, "slot").id(), slot);
    }

    @Override
    public void fit(String itemId, String slotId) {
        fits.computeIfAbsent(Guard.notBlank(slotId, "slotId"), id -> ConcurrentHashMap.newKeySet())
                .add(Guard.notBlank(itemId, "itemId"));
    }

    @Override
    public List<AccessorySlot> slots() {
        return List.copyOf(slots.values());
    }

    @Override
    public List<String> waiting(PlayerId player) {
        return state(player).waiting().stream().map(Stored::itemId).toList();
    }

    @Override
    public Map<String, String> accessories(PlayerId player) {
        Map<String, String> ids = new TreeMap<>();
        state(player).items().forEach((key, item) -> ids.put(key, item.itemId()));
        return ids;
    }

    /**
     * @param player the player
     * @param slotKey a slot's key, such as {@code ring#0}
     * @return the whole item in that slot, if any
     */
    public Optional<Stored> stored(PlayerId player, String slotKey) {
        return Optional.ofNullable(state(player).items().get(slotKey));
    }

    @Override
    public Result<String> equip(PlayerId player, String slotId, int index) {
        return move(player, slotId, index, () -> items.held(player), () -> items.takeHeld(player));
    }

    /**
     * Moves an item from the player's inventory into an accessory slot.
     *
     * @param bagSlot the inventory slot, counted over the hotbar and then the storage
     * @return as {@link #equip}
     */
    public Result<String> equipFromBag(PlayerId player, int bagSlot, String slotId, int index) {
        return move(player, slotId, index, () -> items.bag(player, bagSlot), () -> items.takeBag(player, bagSlot));
    }

    /**
     * Moves an item from the player's inventory into the first free accessory slot it fits.
     *
     * @param bagSlot the inventory slot, counted over the hotbar and then the storage
     * @return as {@link #equip}; {@code Accessory.DoesNotFit} when no free slot takes it
     */
    public Result<String> equipFromBag(PlayerId player, int bagSlot) {
        Optional<String> item = items.bag(player, bagSlot);
        if (item.isEmpty()) {
            return Result.failure(Error.validation(
                    "Accessory.EmptyHand",
                    Text.key("helixcore.refusal.accessory_empty_hand", "There is no item there.")));
        }
        Stored probe = new Stored(item.get(), "");
        for (AccessorySlot slot : slots()) {
            for (int index = 0; index < slot.count(); index++) {
                if (slot.put(index, probe, fits.getOrDefault(slot.id(), Set.of()), state(player))
                        .isSuccess()) {
                    return equipFromBag(player, bagSlot, slot.id(), index);
                }
            }
        }
        return Result.failure(Error.validation(
                "Accessory.DoesNotFit",
                Text.key("helixcore.refusal.accessory_does_not_fit", "That item goes in no free accessory slot.")));
    }

    // One move of a player at a time, by a mark and not a lock: the game is asked on the way, which waits for
    // the player's world thread.
    private Result<String> alone(PlayerId player, Supplier<Result<String>> move) {
        if (!moving.add(player)) {
            return Result.failure(Error.conflict(
                    "Accessory.Busy",
                    Text.key("helixcore.refusal.accessory_busy", "Your last accessory is still on its way.")));
        }
        try {
            return move.get();
        } finally {
            moving.remove(player);
        }
    }

    private Result<String> move(
            PlayerId player,
            String slotId,
            int index,
            Supplier<Optional<String>> look,
            Supplier<Optional<Stored>> take) {
        return alone(player, () -> moveAlone(player, slotId, index, look, take));
    }

    private Result<String> moveAlone(
            PlayerId player,
            String slotId,
            int index,
            Supplier<Optional<String>> look,
            Supplier<Optional<Stored>> take) {
        AccessorySlot slot = slotId == null ? null : slots.get(slotId);
        if (slot == null) {
            return Result.failure(Error.notFound(
                    "Accessory.NoSuchSlot",
                    Text.key("helixcore.refusal.accessory_no_such_slot", "There is no slot {slot}.")
                            .with("slot", slotId)));
        }
        Optional<String> held = look.get();
        if (held.isEmpty()) {
            return Result.failure(Error.validation(
                    "Accessory.EmptyHand",
                    Text.key("helixcore.refusal.accessory_empty_hand_other", "Hold the item you want to put on.")));
        }
        // Checked on the id first, so an item that will be refused never leaves where it is.
        Stored probe = new Stored(held.get(), "");
        Set<String> fitting = fits.getOrDefault(slot.id(), Set.of());
        Result<AccessorySlot.State> allowed = slot.put(index, probe, fitting, state(player));
        if (!allowed.isSuccess()) {
            return Result.failure(allowed.error());
        }
        Optional<Stored> taken = take.get();
        if (taken.isEmpty()) {
            return Result.failure(Error.validation(
                    "Accessory.EmptyHand",
                    Text.key("helixcore.refusal.accessory_empty_hand_other", "Hold the item you want to put on.")));
        }
        Result<AccessorySlot.State> next = slot.put(index, taken.get(), fitting, state(player));
        if (!next.isSuccess()) {
            // The item changed between the look and the take: hand it back.
            if (handed(player, taken.get())) {
                return Result.failure(next.error());
            }
            List<Stored> waiting = new ArrayList<>(state(player).waiting());
            waiting.add(taken.get());
            AccessorySlot.State kept = new AccessorySlot.State(state(player).items(), waiting);
            keep(player, kept);
            refresh(player);
            return Result.failure(Error.conflict(
                    next.error().code(),
                    Text.key(
                                    "helixcore.refusal.accessory_no_room",
                                    "{reason} Your inventory is full: your item is kept and comes back when there is room.")
                            .with("reason", Refusals.said(player, next.error()))));
        }
        change(player, next.value());
        return Result.success(taken.get().itemId());
    }

    @Override
    public Result<String> unequip(PlayerId player, String slotKey) {
        return alone(player, () -> unequipAlone(player, slotKey));
    }

    private Result<String> unequipAlone(PlayerId player, String slotKey) {
        AccessorySlot.State state = state(player);
        Stored item = slotKey == null ? null : state.items().get(slotKey);
        if (item == null) {
            return Result.failure(Error.notFound(
                    "Accessory.EmptySlot", Text.key("helixcore.refusal.accessory_empty_slot", "That slot is empty.")));
        }
        Map<String, Stored> items = new HashMap<>(state.items());
        items.remove(slotKey);
        AccessorySlot.State next = new AccessorySlot.State(items, state.waiting());
        // Saved as gone before it is given: otherwise a save that fails gives a second one after a restart.
        if (!store.trySave(player, next)) {
            return Result.failure(Error.conflict(
                    "Accessory.NotSaved",
                    Text.key(
                            "helixcore.refusal.accessory_not_saved", "That could not be saved, so nothing was done.")));
        }
        if (!handed(player, item)) {
            keep(player, state);
            return Result.failure(Error.conflict(
                    "Accessory.CannotGive",
                    Text.key("helixcore.refusal.accessory_cannot_give", "Make room in your inventory first.")));
        }
        states.put(player, next);
        savedNow(player);
        refresh(player);
        return Result.success(item.itemId());
    }

    /**
     * Looks at what a player carries and sets what their items give, if it changed since the last look. Called
     * every second and when a player joins.
     */
    public void refresh(PlayerId player) {
        refresh(player, departures.stillHere(player));
    }

    private void refresh(PlayerId player, BooleanSupplier here) {
        // Read outside the lock: asking the game waits for the player's world thread.
        Carried now = new Carried(
                Set.copyOf(items.worn(player)),
                items.held(player),
                Set.copyOf(accessories(player).values()));
        synchronized (this) {
            if (!here.getAsBoolean()) {
                states.remove(player); // reading what they wear loaded it again
                return;
            }
            away.remove(player);
            boolean again = stale.remove(player);
            if (now.equals(seen.put(player, now)) && !again) {
                return;
            }
        }
        Later.run(() ->
                Newest.give(() -> gives(player), gives -> powers.set(player, SOURCE, gives), List.<Contribution>of()));
    }

    // What the last look found gives; null once the player left.
    private List<Contribution> gives(PlayerId player) {
        Carried now;
        synchronized (this) {
            now = seen.get(player);
        }
        if (now == null) {
            return null;
        }
        List<Contribution> gives = new ArrayList<>();
        for (ItemPower power : itemPowers) {
            boolean counts = switch (power.where()) {
                case HELD -> now.held().filter(power.itemId()::equals).isPresent();
                case WORN -> now.worn().contains(power.itemId());
                case ACCESSORY -> now.accessories().contains(power.itemId());
                case ANY ->
                    now.held().filter(power.itemId()::equals).isPresent()
                            || now.worn().contains(power.itemId())
                            || now.accessories().contains(power.itemId());
            };
            if (counts) {
                gives.addAll(power.gives());
            }
        }
        for (var upgrade : upgrades.values()) {
            String itemId = upgrade.itemId();
            if (now.held().filter(itemId::equals).isPresent()
                    || now.worn().contains(itemId)
                    || now.accessories().contains(itemId)) {
                gives.addAll(upgrade.at(level(player, itemId)));
            }
        }
        return gives;
    }

    /** Looks at every online player; called every second. */
    public void tick() {
        Map<PlayerId, BooleanSupplier> online = new HashMap<>();
        synchronized (this) {
            seen.keySet().forEach(player -> online.put(player, departures.stillHere(player)));
        }
        online.forEach(this::refresh);
        online.forEach((player, here) -> {
            if (here.getAsBoolean()) {
                handBack(player);
            }
        });
        // Also for those who left: what only memory holds is saved as soon as it can be.
        List.copyOf(unsaved.keySet())
                .forEach(player -> alone(player, () -> {
                    AccessorySlot.State left = unsaved.get(player);
                    if (left != null && store.trySave(player, left)) {
                        savedNow(player);
                    }
                    return Result.success("");
                }));
    }

    // Items that could not be handed back when they should have been.
    private void handBack(PlayerId player) {
        if (state(player).waiting().isEmpty()) {
            return;
        }
        alone(player, () -> {
            AccessorySlot.State before = state(player);
            if (before.waiting().isEmpty()) {
                return Result.success("");
            }
            List<Stored> waiting = new ArrayList<>(before.waiting());
            Stored back = waiting.removeFirst();
            AccessorySlot.State next = new AccessorySlot.State(before.items(), waiting);
            // Saved as gone before it is given: otherwise a save that fails gives it a second time.
            if (!store.trySave(player, next)) {
                return Result.success("");
            }
            if (!handed(player, back)) {
                keep(player, before);
                return Result.success("");
            }
            states.replace(player, next);
            savedNow(player);
            return Result.success(back.itemId());
        });
    }

    /** Drops what is kept in memory for a player who left; their accessories stay saved. */
    public synchronized void forget(PlayerId player) {
        states.remove(player);
        seen.remove(player);
        stale.remove(player);
        departures.left(player);
        if (unsaved.containsKey(player) && away.add(player) && away.size() > UNSAVED_AWAY) {
            PlayerId oldest = away.iterator().next();
            away.remove(oldest);
            AccessorySlot.State lost = unsaved.remove(oldest);
            if (lost != null) {
                log.accept("Too many wait to be saved: what " + oldest.value() + " had is lost: worn " + lost.items()
                        + ", waiting " + lost.waiting());
            }
        }
    }

    // True also when giving broke: the item may have arrived, and a second one is worse than an admin's look.
    private boolean handed(PlayerId player, Stored item) {
        try {
            return items.give(player, item);
        } catch (Throwable broken) {
            log.accept("Giving " + item.itemId() + " to " + player.value()
                    + " broke, so it counts as given: check whether they have it. " + broken);
            return true;
        }
    }

    private void keep(PlayerId player, AccessorySlot.State next) {
        states.put(player, next);
        if (store.trySave(player, next)) {
            savedNow(player);
        } else if (unsaved.put(player, next) == null) {
            log.accept("The accessories of " + player.value() + " are in memory only until they can be saved: worn "
                    + next.items() + ", waiting " + next.waiting());
        }
    }

    // On disk now, so no longer one of the few kept in memory. "away" is only touched under the monitor.
    private synchronized void savedNow(PlayerId player) {
        unsaved.remove(player);
        away.remove(player);
    }

    private AccessorySlot.State state(PlayerId player) {
        return states.computeIfAbsent(player, id -> {
            AccessorySlot.State held = unsaved.get(id);
            return held != null ? held : store.load(id);
        });
    }

    private void change(PlayerId player, AccessorySlot.State next) {
        keep(player, next);
        refresh(player);
    }
}
