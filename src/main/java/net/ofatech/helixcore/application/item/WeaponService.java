package net.ofatech.helixcore.application.item;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.WeaponsApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.item.Weapon;
import net.ofatech.helixcore.domain.model.progress.AskedFacts;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;

/**
 * Keeps players' evolving weapons: their experience, the stages they unlocked, and the stage each is released
 * into right now. Once a second it gives the wielder what the current stage gives, takes the upkeep, and seals
 * a weapon that was put away or can no longer be kept released.
 */
public final class WeaponService implements WeaponsApi {

    private final StateStore<Weapon.State> store;
    private final PowersApi powers;
    private final Function<PlayerId, Optional<String>> held;
    private final Energy energies;
    private final Function<PlayerId, Requirement.Facts> facts;
    private final NeedService.Warnings warnings;
    private final Entries<Weapon> weapons;
    private final Map<PlayerId, Weapon.State> states = new ConcurrentHashMap<>();
    private final Set<PlayerId> online = ConcurrentHashMap.newKeySet();
    // The stage each "player|weapon" is released into now; absent means its first stage.
    private final Map<String, Integer> released = new ConcurrentHashMap<>();
    // The stage whose gifts each "player|weapon" carries now; absent means none (the weapon is not wielded).
    private final Map<String, Integer> carried = new ConcurrentHashMap<>();

    /**
     * @param store where experience and unlocked stages are saved
     * @param powers carries what a stage gives
     * @param held the id of the item a player holds, if any
     * @param energies pays the upkeep of a released stage
     * @param facts the player, for what a stage needs
     * @param warnings tells the wielder when a stage is unlocked or the weapon seals itself
     */
    public WeaponService(
            Tables tables,
            StateStore<Weapon.State> store,
            PowersApi powers,
            Function<PlayerId, Optional<String>> held,
            Energy energies,
            Function<PlayerId, Requirement.Facts> facts,
            NeedService.Warnings warnings) {
        weapons = new Entries<>(tables, "weapons", "Weapons");
        this.store = store;
        this.powers = powers;
        this.held = held;
        this.energies = energies;
        this.facts = facts;
        this.warnings = warnings;
    }

    @Override
    public Subscription register(String modId, int priority, Weapon weapon) {
        return weapons.put(modId, priority, Guard.notNull(weapon, "weapon").id(), weapon);
    }

    /**
     * @return every registered weapon, in id order
     */
    @Override
    public Collection<Weapon> registered() {
        return List.copyOf(weapons.values());
    }

    /** Called for every signal fired: the weapons the player wields gain the experience it is worth. */
    public void onSignal(PlayerId player, String signal, int amount) {
        // What is in the hand is only asked when some weapon cares about this signal.
        if (amount <= 0
                || weapons.values().stream().noneMatch(weapon -> weapon.xpFrom().containsKey(signal))) {
            return;
        }
        // Asked before the lock: it may wait for the world thread, which may be waiting for this lock.
        Optional<String> inHand = held.apply(player);
        synchronized (this) {
            for (Weapon weapon : weapons.values()) {
                Long worth = weapon.xpFrom().get(signal);
                if (worth != null && wields(weapon, inHand)) {
                    save(player, of(player).withXp(weapon.id(), of(player).xp(weapon.id()) + worth * amount));
                }
            }
        }
    }

    /**
     * Gives a player's weapon experience, wielded or not.
     *
     * @return its experience afterwards; zero if there is no such weapon
     */
    @Override
    public synchronized long grow(PlayerId player, String weaponId, long xp) {
        if (!weapons.containsKey(weaponId)) {
            return 0;
        }
        save(player, of(player).withXp(weaponId, Math.max(0, of(player).xp(weaponId) + xp)));
        return of(player).xp(weaponId);
    }

    @Override
    public Result<Weapon.Stage> evolve(PlayerId player, String weaponId) {
        // Asked before the lock, as in onSignal.
        Weapon asked = weapons.get(weaponId);
        Requirement.Facts now = facts.apply(player);
        AskedFacts answered = AskedFacts.of(
                now,
                asked == null
                        ? java.util.stream.Stream.empty()
                        : asked.stages().stream().flatMap(stage -> stage.needs().stream()));
        // A respec may have come since: which nodes are owned is read again, which takes no lock.
        Requirement.Facts who = answered.owning(now::owns);
        List<Runnable> after = new java.util.ArrayList<>();
        Result<Weapon.Stage> result;
        synchronized (this) {
            result = evolve(player, weaponId, who, after);
        }
        after.forEach(this::guarded);
        return result;
    }

    private Result<Weapon.Stage> evolve(PlayerId player, String weaponId, Requirement.Facts who, List<Runnable> after) {
        Weapon weapon = weapons.get(weaponId);
        if (weapon == null) {
            return Result.failure(unknown(weaponId));
        }
        Weapon.State state = of(player);
        int next = state.unlocked(weaponId) + 1;
        if (next >= weapon.stages().size()) {
            return Result.failure(Error.conflict(
                    "Weapons.Complete",
                    Text.key("helixcore.refusal.weapons_complete", "{name} has nothing further to unlock.")
                            .with("name", weapon.name())));
        }
        Optional<Text> blocked = weapon.unready(state, who);
        if (blocked.isPresent()) {
            return Result.failure(Error.conflict(
                    "Weapons.NotReady",
                    Text.key("helixcore.refusal.weapon_not_ready", "{why}.")
                            .with("why", Refusals.said(player, blocked.get()))));
        }
        save(player, state.withUnlocked(weaponId, next));
        Weapon.Stage stage = weapon.stages().get(next);
        if (!stage.notice().isEmpty()) {
            after.add(() -> warnings.post(player, weapon.name(), stage.notice()));
        }
        return Result.success(stage);
    }

    @Override
    public Result<Weapon.Stage> release(PlayerId player, String weaponId) {
        // Asked before the lock, as in onSignal.
        Optional<String> inHand = held.apply(player);
        List<Runnable> after = new java.util.ArrayList<>();
        Result<Weapon.Stage> result;
        synchronized (this) {
            result = release(player, weaponId, inHand, after);
        }
        after.forEach(this::guarded);
        return result;
    }

    private Result<Weapon.Stage> release(
            PlayerId player, String weaponId, Optional<String> inHand, List<Runnable> after) {
        Weapon weapon = weapons.get(weaponId);
        if (weapon == null) {
            return Result.failure(unknown(weaponId));
        }
        if (!wields(weapon, inHand)) {
            return Result.failure(Error.conflict(
                    "Weapons.NotWielded",
                    Text.key("helixcore.refusal.weapons_not_wielded", "You are not holding {name}.")
                            .with("name", weapon.name())));
        }
        int next = released(player, weaponId) + 1;
        if (next > of(player).unlocked(weaponId)) {
            return Result.failure(Error.conflict(
                    "Weapons.NotUnlocked",
                    next >= weapon.stages().size()
                            ? Text.key("helixcore.refusal.weapons_not_unlocked_full", "{name} is fully released.")
                                    .with("name", weapon.name())
                            : Text.key("helixcore.refusal.weapons_not_unlocked_stage", "You have not unlocked {name}.")
                                    .with("name", weapon.stages().get(next).name())));
        }
        released.put(key(player, weaponId), next);
        apply(player, weapon, next, after);
        return Result.success(weapon.stages().get(next));
    }

    @Override
    public void seal(PlayerId player, String weaponId) {
        List<Runnable> after = new java.util.ArrayList<>();
        synchronized (this) {
            Weapon weapon = weapons.get(weaponId);
            if (weapon != null
                    && released.remove(key(player, weaponId)) != null
                    && carried.containsKey(key(player, weaponId))) {
                apply(player, weapon, 0, after);
            }
        }
        after.forEach(this::guarded);
    }

    @Override
    public int released(PlayerId player, String weaponId) {
        return released.getOrDefault(key(player, weaponId), 0);
    }

    @Override
    public Weapon.State of(PlayerId player) {
        return states.computeIfAbsent(player, store::load);
    }

    /** Starts watching a player who joined. */
    public void load(PlayerId player) {
        online.add(player);
    }

    /** Drops what is kept in memory for a player who left; a released weapon is sealed. */
    public synchronized void forget(PlayerId player) {
        online.remove(player);
        states.remove(player);
        released.keySet().removeIf(key -> key.startsWith(player.value() + "|"));
        carried.keySet().removeIf(key -> key.startsWith(player.value() + "|"));
    }

    /** Called every second. */
    public void tick() {
        tick((player, work) -> work.run());
    }

    /**
     * Called every second.
     *
     * @param runner runs one player's share of the work; the game gives it that player's world thread, where
     *     asking what they hold costs no wait
     */
    public void tick(java.util.function.BiConsumer<PlayerId, Runnable> runner) {
        if (weapons.isEmpty()) {
            return;
        }
        for (PlayerId player : online) {
            runner.accept(player, () -> settle(player));
        }
    }

    private volatile java.util.function.Consumer<String> log = line -> {};

    /** @param log where a failed step of a weapon is written */
    public void log(java.util.function.Consumer<String> log) {
        this.log = log;
    }

    // One failing step must not keep the other weapons from paying their upkeep.
    private void guarded(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException | LinkageError e) {
            log.accept("A weapon step failed: " + e);
        }
    }

    private void settle(PlayerId player) {
        if (!online.contains(player)) {
            // Queued before they left: running it now would bring back what forget() dropped.
            return;
        }
        {
            // Asked before the lock: both may wait for the world thread, and a hit on that thread waits for
            // this lock.
            Optional<String> inHand = held.apply(player);
            java.util.Map<String, Double> has = new java.util.HashMap<>();
            for (Weapon weapon : weapons.values()) {
                for (Weapon.Stage stage : weapon.stages()) {
                    stage.upkeep()
                            .ifPresent(cost ->
                                    has.computeIfAbsent(cost.resource(), energy -> energies.available(player, energy)));
                }
            }
            java.util.Map<Weapon, Cost> spent = new java.util.LinkedHashMap<>();
            List<Runnable> after = new java.util.ArrayList<>();
            synchronized (this) {
                settle(player, inHand, has, spent, after);
            }
            after.forEach(this::guarded);
            spent.forEach((weapon, cost) -> guarded(() -> {
                if (!energies.spend(player, cost.resource(), cost.amount())) {
                    List<Runnable> sealed = new java.util.ArrayList<>();
                    synchronized (this) {
                        seal(player, weapon, sealed);
                        apply(player, weapon, 0, sealed);
                    }
                    sealed.forEach(this::guarded);
                }
            }));
        }
    }

    private void settle(
            PlayerId player,
            Optional<String> inHand,
            java.util.Map<String, Double> has,
            java.util.Map<Weapon, Cost> spent,
            List<Runnable> after) {
        {
            for (Weapon weapon : weapons.values()) {
                String key = key(player, weapon.id());
                if (!wields(weapon, inHand)) {
                    // Put away: it is sealed and gives nothing.
                    released.remove(key);
                    if (carried.remove(key) != null) {
                        after.add(() -> give(player, weapon));
                    }
                    continue;
                }
                int stage = released(player, weapon.id());
                Optional<Cost> upkeep = weapon.stages().get(stage).upkeep();
                if (stage > 0 && upkeep.isPresent()) {
                    Cost cost = upkeep.get();
                    if (has.getOrDefault(cost.resource(), 0.0) < cost.amount()) {
                        seal(player, weapon, after);
                        stage = 0;
                    } else {
                        has.merge(cost.resource(), -cost.amount(), Double::sum);
                        spent.put(weapon, cost);
                    }
                }
                apply(player, weapon, stage, after);
            }
        }
    }

    private void seal(PlayerId player, Weapon weapon, List<Runnable> after) {
        released.remove(key(player, weapon.id()));
        after.add(() -> warnings.post(
                player,
                weapon.name(),
                Refusals.said(
                        player, Text.key("helixcore.answer.seals", "It seals itself: you cannot keep it released."))));
    }

    // Gives the wielder what a stage gives, once for each change of stage.
    private void apply(PlayerId player, Weapon weapon, int stage, List<Runnable> after) {
        Integer before = carried.put(key(player, weapon.id()), stage);
        if (before == null || before != stage) {
            after.add(() -> give(player, weapon));
        }
    }

    // Outside the lock, and again if the stage changed meanwhile, so that the last one said is the one carried.
    private void give(PlayerId player, Weapon weapon) {
        Integer stage;
        do {
            stage = carried.get(key(player, weapon.id()));
            powers.set(
                    player,
                    source(weapon),
                    stage == null ? List.of() : weapon.stages().get(stage).gives());
        } while (!java.util.Objects.equals(stage, carried.get(key(player, weapon.id()))));
    }

    private static boolean wields(Weapon weapon, Optional<String> inHand) {
        return weapon.itemId().isEmpty()
                || inHand.filter(weapon.itemId()::equalsIgnoreCase).isPresent();
    }

    private void save(PlayerId player, Weapon.State next) {
        states.put(player, next);
        store.save(player, next);
    }

    private static String source(Weapon weapon) {
        return "weapon:" + weapon.id();
    }

    private static String key(PlayerId player, String weaponId) {
        return player.value() + "|" + weaponId;
    }

    private static Error unknown(String weaponId) {
        return Error.notFound(
                "Weapons.Unknown",
                Text.key("helixcore.refusal.weapons_unknown", "There is no weapon {name}.")
                        .with("name", weaponId));
    }
}
