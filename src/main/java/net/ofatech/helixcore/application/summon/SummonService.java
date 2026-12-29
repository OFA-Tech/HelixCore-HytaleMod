package net.ofatech.helixcore.application.summon;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntBiFunction;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.IndividualsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.SummonsApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.contract.ContractService;
import net.ofatech.helixcore.application.contract.GearMoves;
import net.ofatech.helixcore.application.creature.CreatureGearPowers;
import net.ofatech.helixcore.application.group.CreatureHarm;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.individual.CreatureKind;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CreatureSight;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.IndividualStore;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Summoner;
import net.ofatech.helixcore.domain.ports.WildCreatures;

public final class SummonService implements SummonsApi, IndividualsApi, Settlers {

    private static final String KILL = "kill:";

    private final Summoner summoner;
    private final StateStore<Summon.State> store;
    private final BiConsumer<PlayerId, String> signal;
    private final Clock clock;
    private final Stances stances = new Stances();
    // shortcut: kept in memory, so a restart ends every wait.
    private final Map<UUID, Instant> called = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile java.util.function.Supplier<java.time.Duration> callWait = () -> java.time.Duration.ZERO;
    private final Entries<Summon> summons;
    private final Map<PlayerId, Summon.State> states = new ConcurrentHashMap<>();
    // How often each player was forgotten, so that work begun before does not bring anything back.
    // Only what belongs to somebody online is kept, and so settled every second. The value is one per visit: work
    // that began before a player left finds it gone, or another one after they came back.
    private final Map<PlayerId, Object> online = new ConcurrentHashMap<>();
    private final Map<PlayerId, Kill> lastKills = new HashMap<>();
    private static final String PARTNER = "partner:";
    // "player|summon" of every owner carrying what a partner out gives, so it is given and taken once.
    private final java.util.Set<String> carrying = ConcurrentHashMap.newKeySet();
    private volatile PowersApi powers;
    private volatile Energy energy;
    private volatile NeedService.Warnings warnings;

    private final Map<UUID, Individual> records = new LinkedHashMap<>();
    private final List<Consumer<IndividualsApi.Change>> listeners = new CopyOnWriteArrayList<>();
    private IndividualStore individuals;
    // Held while a record's file is written or deleted, so that an older state cannot follow a newer one or a
    // release. Taken before this monitor, never with it held.
    private final Object files = new Object();
    private final Map<UUID, UUID> bodyRecords = new HashMap<>();
    // The camp members among them, by body: read without the monitor, since every hit on the server asks.
    private final Map<UUID, Settlers.Of> members = new ConcurrentHashMap<>();
    // Records that learnt something their file does not have, and when each was last written for that.
    private final java.util.Set<UUID> unwritten = new java.util.LinkedHashSet<>();
    private final Map<UUID, Instant> written = new HashMap<>();
    private Executor writer = Runnable::run;
    private boolean writing;
    private static final Duration KEPT_EVERY = Duration.ofSeconds(30);
    // Nothing waits for a world thread and nothing is written while this monitor is held, as world threads take it.
    // A change to what a player owns holds their turn instead, and a second one is refused meanwhile.
    private final Map<PlayerId, Turn> turns = new HashMap<>();
    private int naming;
    // For tests: runs once, straight after the next record is saved and put, with no monitor held.
    Runnable onceKept = () -> {};
    private IntSupplier perPlayer;
    private IntSupplier perServer;
    private Executor news;
    private BiConsumer<String, Throwable> errors = (message, error) -> {};

    /** The role of what a player killed last, and when. */
    private record Kill(String role, Instant at) {}

    private static final class Turn {
        // Set when the player left or sent their summons away while this change was still under way.
        private boolean cancelled;
        // What the player owns, read before the monitor is taken.
        private Summon.State state;
        private IndividualsApi.Change news;
    }

    /**
     * @param summoner puts summons in the world
     * @param store where what players own is saved
     * @param signal receives {@code capture:<id>}
     * @param clock the time
     */
    public SummonService(
            Tables tables,
            Summoner summoner,
            StateStore<Summon.State> store,
            BiConsumer<PlayerId, String> signal,
            Clock clock) {
        summons = new Entries<>(tables, "summons", "Summons");
        kinds = new Entries<>(tables, "creature-kinds", Text.key("helixcore.table.creature_kinds", "Creature kinds"));
        this.summoner = summoner;
        this.store = store;
        this.signal = signal;
        this.clock = clock;
    }

    @Override
    public Subscription register(String modId, int priority, Summon summon) {
        if (Adoptable.leaves(Guard.notNull(summon, "summon").role())) {
            log.accept("The summon " + summon.id() + " of " + modId + " is refused: its kind " + summon.role()
                    + " wanders off by itself, so the game would take it away.");
            return () -> {};
        }
        Subscription added = summons.put(modId, priority, summon.id(), summon);
        bind(summon.id());
        return () -> {
            added.close();
            bind(summon.id());
        };
    }

    /**
     * Lets partners give to and cost their owners.
     *
     * @param powers carries what a partner out gives its owner
     * @param energy pays a partner's upkeep
     * @param warnings tells an owner when their partners leave
     */
    public void bonds(PowersApi powers, Energy energy, NeedService.Warnings warnings) {
        this.powers = powers;
        this.energy = energy;
        this.warnings = warnings;
    }

    @Override
    public void order(PlayerId player, Summon.Order order) {
        switch (order) {
            case ASSIST -> summoner.passive(player, false);
            case PASSIVE -> summoner.passive(player, true);
            case RECALL -> summoner.recall(player);
        }
    }

    /**
     * Called every second: partners that strayed come back, owners carry what their partners give, and upkeep
     * is paid.
     *
     * @param runner runs one player's share of the work, on their world thread in the game
     */
    public void tick(BiConsumer<PlayerId, Runnable> runner) {
        guarded("look after the summons", summoner::tick);
        if (powers == null) {
            return;
        }
        for (PlayerId player : List.copyOf(states.keySet())) {
            guarded(
                    "settle the summons of " + player.value(),
                    () -> runner.accept(
                            player, () -> guarded("settle the summons of " + player.value(), () -> settle(player))));
        }
    }

    // Holds no monitor: the energy, the powers and the warning may each wait for another world.
    private void settle(PlayerId player) {
        Object departed = visit(player);
        if (!states.containsKey(player)) {
            return;
        }
        for (Summon summon : registered()) {
            Summon.Bond bond = summon.bond();
            if (bond.gives().isEmpty() && bond.upkeep().isEmpty()) {
                continue;
            }
            int active = summoner.active(player, summon.id());
            if (active > 0 && bond.upkeep().isPresent()) {
                Cost cost = bond.upkeep().get();
                double due = cost.amount() * active;
                if (energy.available(player, cost.resource()) < due || !energy.spend(player, cost.resource(), due)) {
                    cancel(player);
                    summoner.dismiss(player);
                    warnings.post(
                            player,
                            summon.name(),
                            Refusals.said(
                                    player,
                                    Text.key(
                                            "helixcore.answer.cannot_keep",
                                            "You cannot keep it at your side any longer.")));
                    active = 0;
                }
            }
            String key = player.value() + "|" + summon.id();
            if (active > 0) {
                if (carrying.add(key)) {
                    powers.set(player, PARTNER + summon.id(), bond.gives());
                    // Forgotten, or taken back by another run, while it was on its way.
                    if (visit(player) != departed || !carrying.contains(key)) {
                        carrying.remove(key);
                        powers.set(player, PARTNER + summon.id(), List.of());
                    }
                }
            } else if (carrying.remove(key)) {
                powers.set(player, PARTNER + summon.id(), List.of());
            }
        }
    }

    /** Reads what a player owns, so that no world thread has to. */
    public void joined(PlayerId player) {
        online.put(player, new Object());
        state(player);
    }

    public Collection<Summon> registered() {
        return summons.values();
    }

    /** Called for every signal fired: remembers what a player killed last, so they can capture it. */
    public synchronized void onSignal(PlayerId player, String name) {
        if (name.startsWith(KILL) && online.containsKey(player)) {
            lastKills.put(player, new Kill(name.substring(KILL.length()), clock.instant()));
        }
    }

    @Override
    public Result<Summon> give(PlayerId player, String summonId) {
        Summon summon = summonId == null ? null : summons.get(summonId);
        if (summon == null) {
            return unknown(summonId);
        }
        Result<Summon> given = alone(player, turn -> {
            Summon.State now = known(turn, player);
            int owned = now.owned().getOrDefault(summon.id(), 0);
            if (owned >= summon.max()) {
                return Result.failure(Error.conflict(
                        "Summon.Full",
                        Text.key("helixcore.refusal.summon_full", "You cannot own more than {max} of {name}.")
                                .with("max", summon.max(), "name", summon.name())));
            }
            Summon.State next = now.with(summon.id(), owned + 1);
            if (!store.trySave(player, next)) {
                return Result.failure(Error.failure(
                        "Summon.NotSaved",
                        Text.key(
                                "helixcore.refusal.summon_not_saved",
                                "That could not be saved, so nothing was done.")));
            }
            synchronized (this) {
                turn.state = next;
                states.computeIfPresent(player, (id, before) -> next);
            }
            return Result.success(summon);
        });
        if (given.isSuccess()) {
            signal.accept(player, "capture:" + summon.id());
        }
        return given;
    }

    @Override
    public Result<Summon> captureRecent(PlayerId player) {
        Summon summon;
        Kill kill;
        Object departed;
        synchronized (this) {
            departed = visit(player);
            kill = lastKills.get(player);
            summon = kill == null || clock.instant().isAfter(kill.at().plusSeconds(CAPTURE_SECONDS))
                    ? null
                    : registered().stream()
                            .filter(candidate -> candidate
                                    .capturedFrom()
                                    .filter(kill.role()::equals)
                                    .isPresent())
                            .findFirst()
                            .orElse(null);
            if (summon == null) {
                return Result.failure(Error.notFound(
                        "Summon.NothingToCapture",
                        Text.key("helixcore.refusal.summon_nothing", "There is nothing here to capture.")));
            }
            // One capture per kill: taken before anything is given.
            lastKills.remove(player);
        }
        Result<Summon> given = give(player, summon.id());
        if (!given.isSuccess()) {
            synchronized (this) {
                // Unless they left, or have killed something newer.
                if (visit(player) == departed) {
                    lastKills.putIfAbsent(player, kill);
                }
            }
        }
        return given;
    }

    @Override
    public Result<Summon> call(PlayerId player, String summonId) {
        Summon summon = summonId == null ? null : summons.get(summonId);
        if (summon == null) {
            return unknown(summonId);
        }
        return alone(player, turn -> callKind(turn, player, summon));
    }

    private Result<Summon> callKind(Turn turn, PlayerId player, Summon summon) {
        UUID away = null;
        UUID stale = null;
        synchronized (this) {
            int owned = known(turn, player).owned().getOrDefault(summon.id(), 0) - lost(player, summon.id());
            List<Individual> named = of(player).stream()
                    .filter(individual -> summon.id().equals(individual.summonId()))
                    .toList();
            List<Summoner.Out> out = summoner.out(player, summon.id());
            List<Summoner.Out> unnamed =
                    out.stream().filter(body -> body.record() == null).toList();
            if (unnamed.size() >= owned - named.size() || out.size() >= owned) {
                Optional<Summoner.Out> unloaded =
                        unnamed.stream().filter(body -> !body.present()).findFirst();
                if (unloaded.isPresent()) {
                    stale = unloaded.get().body();
                } else {
                    // Calling the kind also calls a named one that is not there.
                    away = named.stream()
                            .filter(individual -> out.stream()
                                    .noneMatch(body -> individual.id().equals(body.record()) && body.present()))
                            .map(Individual::id)
                            .findFirst()
                            .orElse(null);
                    if (away == null) {
                        return notOwned(summon, owned);
                    }
                }
            }
        }
        if (stale != null) {
            summoner.dismiss(player, stale);
        }
        if (away != null) {
            Result<Individual> called = callRecord(turn, player, away);
            return called.isSuccess() ? Result.success(summon) : Result.failure(called.error());
        }
        return spawn(turn, player, summon, UUID.randomUUID(), null, null)
                ? Result.success(summon)
                : cannotSpawn(summon.name());
    }

    /**
     * What makes named summons possible; without it there are none.
     *
     * @param news where listeners are told
     */
    public synchronized void records(
            IndividualStore store,
            IntSupplier perPlayer,
            IntSupplier perServer,
            Executor news,
            BiConsumer<String, Throwable> errors) {
        this.individuals = store;
        this.perPlayer = perPlayer;
        this.perServer = perServer;
        this.news = news;
        this.errors = errors;
        // A name from disk is checked like a new one; one that fails is not shown.
        store.load()
                .forEach(individual -> put(
                        individual.name() == null
                                ? individual
                                : individual.named(
                                        Individual.clean(individual.name()).orElse(null))));
    }

    /**
     * @return what the record of this body keeps; null when the body has no record, or the record nothing yet
     */
    public synchronized Individual.Lived lived(UUID body) {
        Individual found = records.get(bodyRecords.get(body));
        return found == null ? null : found.lived();
    }

    /** What the record's body has now. Only the last body made for a record teaches it. */
    public synchronized void lives(UUID body, Individual.Lived now) {
        learnt(records.get(bodyRecords.get(body)), now);
    }

    public synchronized void remembers(UUID body, CreatureMemory memory) {
        Individual found = records.get(bodyRecords.get(body));
        if (found != null && found.lived() != null) {
            learnt(found, found.lived().remembering(memory));
        }
    }

    public synchronized void forgotten(UUID player, Instant at) {
        for (Individual found : List.copyOf(records.values())) {
            if (found.lived() != null) {
                CreatureMemory left = found.lived().memory().forgetting(Map.of(player, at));
                learnt(found, found.lived().remembering(left));
            }
        }
    }

    // With the monitor held.
    private void learnt(Individual found, Individual.Lived now) {
        if (found != null && !now.equals(found.lived())) {
            records.put(found.id(), found.living(now));
            unwritten.add(found.id());
        }
    }

    /** The body left the world: what its record learnt is written at the next round. */
    public synchronized void bodyLeft(UUID body) {
        written.remove(bodyRecords.get(body));
    }

    public synchronized void keepOn(Executor thread) {
        writer = thread;
    }

    /** Writes, off the caller's thread, what records learnt; each at most once in 30 seconds. Called every second. */
    public void keep() {
        Executor on;
        List<UUID> due;
        synchronized (this) {
            Instant now = clock.instant();
            // A record that is released, or no longer a group's, is never retried and must not keep an outage open.
            unsettling.removeIf(
                    id -> !records.containsKey(id) || records.get(id).group() == null);
            unwritable.retainAll(records.keySet());
            unsaved.retainAll(records.keySet());
            due = unwritten.stream()
                    .filter(id -> !written.containsKey(id)
                            || !now.isBefore(written.get(id).plus(KEPT_EVERY)))
                    .toList();
            if (writing || due.isEmpty() && records.values().stream().noneMatch(one -> one.group() != null)) {
                return;
            }
            writing = true;
            on = writer;
        }
        try {
            on.execute(() -> {
                try {
                    settle();
                } finally {
                    try {
                        due.forEach(this::writeGuarded);
                    } finally {
                        synchronized (this) {
                            writing = false;
                        }
                    }
                }
            });
        } catch (RejectedExecutionException e) {
            // The server is stopping, and flush writes what is left.
            synchronized (this) {
                writing = false;
            }
        }
    }

    // A group's records follow its leader, and go to the last one once it is certainly gone. Every record is looked
    // at, so a leader changed, an end, a creature saved into a group that was ending and a save that failed are all
    // caught, also after a crash.
    private void settle() {
        GroupService asked = groups;
        if (asked == null) {
            return;
        }
        List<Individual> held;
        synchronized (this) {
            Instant now = clock.instant();
            held = records.values().stream()
                    .filter(one -> one.group() != null)
                    .filter(one -> !written.containsKey(one.id())
                            || !now.isBefore(written.get(one.id()).plus(KEPT_EVERY))
                            || !unsettled.contains(one.id()))
                    .toList();
        }
        held.forEach(one -> apart(unsettling, one.id(), () -> settle(asked, one)));
        // One who left the group, or lost the rank for its creatures, orders them no longer.
        for (Stances.Ordered order : stances.ordered()) {
            Optional<Individual> one = recordOf(order.body()).filter(found -> found.group() != null);
            if (one.isPresent()
                    && !asked.allowed(order.owner(), one.get().group(), Group.Permission.CREATURES)
                            .isSuccess()) {
                stances.end(order.body());
            }
        }
    }

    private void settle(GroupService asked, Individual one) {
        UUID leader = asked.find(one.group()).map(Group::owner).orElse(null);
        if (leader != null ? leader.equals(one.heir()) : !asked.gone(one.group())) {
            return;
        }
        unturned(turn -> claimed(one.id(), () -> {
            Individual now;
            synchronized (this) {
                now = records.get(one.id());
            }
            if (now == null || !one.group().equals(now.group())) {
                return noRecord();
            }
            Individual next = leader != null
                    ? now.heldBy(now.group(), leader)
                    : now.ownedBy(asked.lastOwner(now.group()).orElse(now.heir()));
            // Marked first, so that a save that throws waits too and is not tried every second.
            synchronized (this) {
                unsettled.add(one.id());
                written.put(one.id(), clock.instant());
            }
            boolean saved = save(next);
            if (saved) {
                synchronized (this) {
                    unsettled.remove(one.id());
                }
            }
            if (saved && leader == null) {
                turn.news = new IndividualsApi.Change(IndividualsApi.Change.Kind.CHANGED, next);
            }
            return saved ? Result.success(next) : notSaved();
        }));
    }

    /**
     * Writes all that is unwritten, for the stop of the server.
     *
     * @return false when that did not happen within the limit
     */
    public boolean flush(Duration limit) {
        List<UUID> all;
        Executor on;
        synchronized (this) {
            all = List.copyOf(unwritten);
            on = writer;
        }
        try {
            CompletableFuture.runAsync(() -> all.forEach(this::writeGuarded), on)
                    .get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | RejectedExecutionException e) {
            errors.accept("Not all creatures could be saved in time", e);
            return false;
        }
        synchronized (this) {
            return unwritten.isEmpty();
        }
    }

    private final Set<UUID> unsettling = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<UUID> unwritable = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private final Set<UUID> unsaved = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Whether what records learnt is reaching the disk. */
    public boolean saved() {
        return individuals.kept() && unsaved.isEmpty() && unsettling.isEmpty() && unwritable.isEmpty();
    }

    /** The level the record of this body keeps. */
    public synchronized java.util.OptionalInt level(UUID body) {
        Individual.Lived found = lived(body);
        return found == null ? java.util.OptionalInt.empty() : java.util.OptionalInt.of(found.level());
    }

    private void writeGuarded(UUID id) {
        apart(unwritable, id, () -> write(id));
    }

    // One record that fails does not stop the others. An outage is logged once, until no record is failing.
    private void apart(Set<UUID> failing, UUID id, Runnable work) {
        try {
            work.run();
            failing.remove(id);
        } catch (RuntimeException | java.lang.Error e) {
            boolean first = unsettling.isEmpty() && unwritable.isEmpty();
            failing.add(id);
            if (first) {
                errors.accept("Could not save the creature " + id, e);
            }
        }
    }

    private void write(UUID id) {
        synchronized (files) {
            Individual now;
            synchronized (this) {
                now = records.get(id);
                if (now == null || !unwritten.remove(id)) {
                    return;
                }
                written.put(id, clock.instant());
            }
            boolean saved = false;
            try {
                saved = individuals.save(now);
            } finally {
                if (saved) {
                    unsaved.remove(id);
                } else {
                    unsaved.add(id);
                    synchronized (this) {
                        unwritten.add(id);
                    }
                }
            }
        }
    }

    // A change made by a player or admin: written at once, with what was learnt up to now, and then kept.
    private boolean save(Individual next) {
        return save(next, () -> {});
    }

    // placed runs in the same block as the put: a held place is given back there and never counts twice.
    private boolean save(Individual next, Runnable placed) {
        synchronized (files) {
            Individual whole;
            synchronized (this) {
                Individual known = records.get(next.id());
                whole = known == null ? next : since(known, next);
            }
            synchronized (this) {
                whole = withoutReleased(whole);
            }
            if (!individuals.save(whole)) {
                return false;
            }
            synchronized (this) {
                put(whole);
                placed.run();
            }
        }
        Runnable then = onceKept;
        onceKept = () -> {};
        then.run();
        return true;
    }

    // With the monitor held. A tie goes only when the other record is certainly gone, not merely unreadable.
    private Individual withoutReleased(Individual next) {
        List<Individual.Tie> kept = next.ties().stream()
                .filter(tie -> tie.record() == null
                        || records.containsKey(tie.record())
                        || individuals.broken().containsKey(tie.record()))
                .toList();
        return kept.size() == next.ties().size() ? next : next.tied(kept);
    }

    private static final Map<String, String> INVERSE =
            Map.of("parent", "child", "child", "parent", "partner", "partner");
    private static final Pattern MODS_OWN = Pattern.compile("[^\\s:]+:[^\\s:]+");
    private static final int FIELD_LENGTH = 256;
    private static final int FIELDS_PER_MOD = 16;

    @Override
    public synchronized List<IndividualsApi.Tied> ties(UUID id) {
        Individual found = records.get(id);
        if (found == null) {
            return List.of();
        }
        Map<Object, IndividualsApi.Tied> all = new LinkedHashMap<>();
        for (Individual.Tie tie : found.ties()) {
            boolean there = tie.record() == null || records.containsKey(tie.record());
            if (there || individuals.broken().containsKey(tie.record())) {
                seen(all, new IndividualsApi.Tied(tie, false, !there));
            }
        }
        for (Individual other : records.values()) {
            for (Individual.Tie tie : other.ties()) {
                if (id.equals(tie.record())) {
                    String kind = INVERSE.getOrDefault(tie.kind(), tie.kind());
                    seen(all, new IndividualsApi.Tied(new Individual.Tie(kind, other.id(), null), true, false));
                }
            }
        }
        return List.copyOf(all.values());
    }

    // A built-in tie held by both records is one; a mod's kind has a direction, so it is two.
    private static void seen(Map<Object, IndividualsApi.Tied> all, IndividualsApi.Tied tied) {
        all.putIfAbsent(INVERSE.containsKey(tied.tie().kind()) ? tied.tie() : tied, tied);
    }

    @Override
    public Result<Individual> tie(UUID id, Individual.Tie tie) {
        Guard.notNull(tie, "tie");
        if (!INVERSE.containsKey(tie.kind()) && !MODS_OWN.matcher(tie.kind()).matches() || id.equals(tie.record())) {
            return refused("Individual.Tie", Text.key("helixcore.refusal.creature_tie", "That tie cannot be made."));
        }
        return changing(id, now -> {
            synchronized (this) {
                if (tie.record() != null && !records.containsKey(tie.record())) {
                    return null;
                }
            }
            boolean builtIn = INVERSE.containsKey(tie.kind());
            if (ties(id).stream().anyMatch(one -> one.tie().equals(tie) && (builtIn || !one.theirs()))) {
                return now;
            }
            List<Individual.Tie> next = new ArrayList<>(now.ties());
            next.add(tie);
            return now.tied(next);
        });
    }

    @Override
    public Result<Individual> untie(UUID id, Individual.Tie tie) {
        Guard.notNull(tie, "tie");
        Result<Individual> own = changing(id, now -> without(now, tie));
        String back = INVERSE.get(tie.kind());
        if (!own.isSuccess()
                || back == null
                || tie.record() == null
                || find(tie.record()).isEmpty()) {
            return own;
        }
        Result<Individual> theirs = changing(tie.record(), now -> without(now, new Individual.Tie(back, id, null)));
        return theirs.isSuccess() ? own : theirs;
    }

    private static Individual without(Individual found, Individual.Tie tie) {
        List<Individual.Tie> next =
                found.ties().stream().filter(one -> !one.equals(tie)).toList();
        return next.size() == found.ties().size() ? found : found.tied(next);
    }

    @Override
    public synchronized Optional<String> field(UUID id, String key) {
        return Optional.ofNullable(records.get(id)).map(found -> found.fields().get(key));
    }

    @Override
    public Result<Individual> setField(UUID id, String key, String value) {
        Result<Individual> wrong = refused(
                "Individual.Field",
                Text.key(
                        "helixcore.refusal.creature_field",
                        "That cannot be kept: the key is mymod:name, at most 16 of them, each at most 256 characters."));
        if (Individual.TOWNSPERSON.equals(key) || Individual.LEFT.equals(key)) {
            return townsperson();
        }
        if (key == null
                || key.length() > FIELD_LENGTH
                || !MODS_OWN.matcher(key).matches()
                || value != null && value.length() > FIELD_LENGTH) {
            return wrong;
        }
        String mod = key.substring(0, key.indexOf(':') + 1);
        boolean[] full = new boolean[1];
        Result<Individual> done = changing(id, now -> {
            Map<String, String> next = new HashMap<>(now.fields());
            if (value == null) {
                next.remove(key);
            } else if (!next.containsKey(key)
                    && next.keySet().stream().filter(one -> one.startsWith(mod)).count() >= FIELDS_PER_MOD) {
                full[0] = true;
                return now;
            } else {
                next.put(key, value);
            }
            return next.equals(now.fields()) ? now : now.noting(next);
        });
        return full[0] ? wrong : done;
    }

    // A mod's change to one record, with no player's right asked. The change gives back the same record when there is
    // nothing to do, and null when what it names is not there.
    private Result<Individual> changing(UUID id, UnaryOperator<Individual> change) {
        return unturned(turn -> claimed(id, () -> {
            Individual now;
            synchronized (this) {
                now = records.get(id);
            }
            Individual next = now == null ? null : change.apply(now);
            if (next == null) {
                return noRecord();
            }
            if (next == now) {
                return Result.success(now);
            }
            if (!save(next)) {
                return notSaved();
            }
            synchronized (this) {
                next = records.get(id);
            }
            turn.news = new IndividualsApi.Change(IndividualsApi.Change.Kind.CHANGED, next);
            return Result.success(next);
        }));
    }

    private void end(UUID body) {
        if (body != null) {
            stances.end(body);
        }
    }

    private void gone(UUID body) {
        if (body != null) {
            stances.gone(body);
        }
    }

    // With the monitor held. What was learnt meanwhile is newer than what the change carries.
    private void put(Individual next) {
        Individual old = records.get(next.id());
        if (old != null) {
            bodyRecords.remove(old.body());
            next = since(old, next);
            if (!Objects.equals(old.body(), next.body())) {
                gone(old.body());
            } else if (!Objects.equals(old.owner(), next.owner()) || !Objects.equals(old.group(), next.group())) {
                end(old.body());
            }
        }
        records.put(next.id(), next);
        // Still theirs, so that it is removed when it loads, also if it never got a mark.
        UUID left = next.left();
        if (left != null) {
            bodyRecords.put(left, next.id());
        }
        if (next.body() != null) {
            bodyRecords.put(next.body(), next.id());
            if (next.camp() != null) {
                members.put(next.body(), new Settlers.Of(next.camp(), next.id()));
            } else {
                members.remove(next.body());
            }
        }
        if (old != null && old.body() != null && !old.body().equals(next.body())) {
            members.remove(old.body());
        }
    }

    // A change made from an older copy keeps what the body taught and that it died.
    private static Individual since(Individual known, Individual next) {
        Individual whole = next.living(known.lived());
        // With the same body, a world it entered while the change was written is the newer one.
        if (whole.body() != null && whole.body().equals(known.body())) {
            whole = whole.at(known.body(), known.world());
        }
        boolean stale = known.diedAt() != null && whole.diedAt() == null && whole.revivals() <= known.revivals();
        return stale ? whole.died(known.diedAt()) : whole;
    }

    // A dead creature's record counts against the server limit only.
    private static int alive(List<Individual> owned) {
        return (int) owned.stream().filter(one -> one.diedAt() == null).count();
    }

    // Records that cannot be read but say they are this player's; with a summon, only those of that kind.
    private int lost(PlayerId owner, String summonId) {
        return individuals == null
                ? 0
                : (int) individuals.broken().values().stream()
                        .filter(one -> owner.value().equals(one.player()))
                        // A record whose kind cannot be read counts for every kind: rather one too few out.
                        .filter(one -> summonId == null
                                || one.role() == null && (one.summonId() == null || summonId.equals(one.summonId())))
                        .count();
    }

    @Override
    public synchronized List<Individual> of(PlayerId owner) {
        return owner == null
                ? List.of()
                : records.values().stream()
                        .filter(individual -> owner.value().equals(individual.owner()))
                        .toList();
    }

    /** The player's own and those of every group they are in: what they may see. */
    public List<Individual> reachable(PlayerId player) {
        List<Individual> all = new ArrayList<>(of(player));
        GroupService asked = groups;
        if (asked != null) {
            asked.all(player).forEach(group -> all.addAll(ofGroup(group.id())));
        }
        return all;
    }

    public record Offering(PlayerId giver, Individual creature, String groupId) {}

    /** The offers this player can accept now. */
    public List<Offering> offersTo(PlayerId player) {
        List<Offering> open = new ArrayList<>();
        synchronized (this) {
            offers.forEach((giver, offer) -> {
                if (stands(giver, offer)
                        && (offer.to().groupId() != null
                                || player.equals(offer.to().player()))) {
                    open.add(new Offering(
                            giver, records.get(offer.record()), offer.to().groupId()));
                }
            });
        }
        GroupService asked = groups;
        // Outside the monitor: the groups and the ignore list are asked.
        open.removeIf(one -> ignores.test(player, one.giver())
                || one.groupId() != null
                        && (player.equals(one.giver())
                                || asked == null
                                || !asked.may(player, one.groupId(), Group.Permission.CREATURES)));
        return open;
    }

    @Override
    public synchronized List<Individual> ofGroup(String groupId) {
        return records.values().stream()
                .filter(one -> groupId != null && groupId.equals(one.group()))
                .toList();
    }

    /** Whether a gear move to or from this creature is still open. */
    private boolean creatureHasOpenGearMove(UUID id) {
        return contracts != null && contracts.gearMoveIsOpen(id);
    }

    /** Refuses when a gear move to or from this creature is open; null when it may proceed. */
    private Result<Individual> creatureMoving(UUID id) {
        if (creatureHasOpenGearMove(id)) {
            return refused(
                    "Gear.CreatureMoving",
                    Text.key(
                            "helixcore.refusal.gear_creature_moving",
                            "That creature still has items on their way. Wait for them to finish or settle the move."));
        }
        return null;
    }

    /** Refuses giving a creature that wears gear to a player or to nobody; a group may still take it. */
    private Result<Individual> creatureWearsGear(Individual found, IndividualsApi.Recipient to) {
        // The record copy can be stale: GearMoves writes gear to the store, but nothing updates this record's gear
        // until a restart. Read the store so a creature that just got gear is not handed away with it still on.
        Individual current = found;
        if (individuals != null) {
            current = individuals.find(found.id()).orElse(found);
        }
        if (to.groupId() != null || current.gear().isEmpty()) {
            return null;
        }
        return refused(
                "Gear.CreatureWearsGear",
                Text.key(
                        "helixcore.refusal.gear_creature_wears_gear",
                        "That creature wears gear. Give it to a group, or take its gear off first."));
    }

    @Override
    public synchronized List<Individual> all() {
        return List.copyOf(records.values());
    }

    @Override
    public Result<List<Stored>> gear(UUID id) {
        return gearMoves.gear(id);
    }

    @Override
    public CompletableFuture<Result<Boolean>> giveGear(PlayerId player, UUID creature) {
        return gearMoves.giveHeld(player, creature);
    }

    @Override
    public CompletableFuture<Result<Boolean>> takeGear(PlayerId player, UUID creature, Stored item) {
        return gearMoves.take(player, creature, item);
    }

    @Override
    public Set<UUID> collectableGear(PlayerId player) {
        return gearMoves.collectable(player);
    }

    @Override
    public CompletableFuture<Result<Integer>> collectGear(PlayerId player, UUID creature) {
        return gearMoves.collect(player, creature);
    }

    @Override
    public synchronized Optional<Individual> find(UUID id) {
        return Optional.ofNullable(records.get(id));
    }

    @Override
    public synchronized Optional<Individual> findByBody(UUID body) {
        return Optional.ofNullable(records.get(bodyRecords.get(body)));
    }

    @Override
    public Optional<Answerer> answererOf(UUID body) {
        return CreatureHarm.answerer(summoner.owner(body), () -> findByBody(body));
    }

    // Holds no lock of its own across the others: each question takes only what it needs.
    @Override
    public boolean keeps(UUID body) {
        return answeredFor(body)
                || findByBody(body).isPresent()
                || taken.test(body)
                || players.test(body)
                || unread(body);
    }

    private boolean unread(UUID body) {
        synchronized (this) {
            if (unread.contains(body)) {
                return true;
            }
        }
        return summoner.unread(body);
    }

    @Override
    public synchronized Damaged damaged() {
        if (individuals == null) {
            return new Damaged(0, 0);
        }
        var broken = individuals.broken();
        return new Damaged(broken.size(), (int)
                broken.values().stream().filter(one -> one.player() == null).count());
    }

    @Override
    public Subscription listen(Consumer<IndividualsApi.Change> listener) {
        listeners.add(Guard.notNull(listener, "listener"));
        return () -> listeners.remove(listener);
    }

    /** Whether this record has a body in the world now. */
    public boolean isOut(Individual individual) {
        if (individual.isAdopted()) {
            return wild.loaded(individual.body());
        }
        return summoner.out(PlayerId.of(individual.owner()), individual.summonId()).stream()
                .anyMatch(body -> individual.id().equals(body.record()) && body.present());
    }

    private volatile CreatureSight sight;

    public void sight(CreatureSight sight) {
        this.sight = sight;
    }

    /** Asks for fresh readings of what these players' creatures that are out look like. */
    public void watch(java.util.Collection<PlayerId> players) {
        CreatureSight eyes = sight;
        if (eyes == null) {
            return;
        }
        Set<UUID> bodies = new java.util.HashSet<>();
        players.forEach(player -> of(player).forEach(one -> here(one).ifPresent(bodies::add)));
        eyes.watch(bodies);
    }

    @Override
    public Whereabouts whereabouts(Individual one) {
        if (one.diedAt() != null) {
            return new Whereabouts(Whereabouts.State.DEAD, null);
        }
        Optional<UUID> body = here(one);
        if (body.isPresent()) {
            CreatureSight eyes = sight;
            return new Whereabouts(
                    Whereabouts.State.HERE,
                    eyes == null ? null : eyes.of(body.get()).orElse(null));
        }
        // Sending an adopted creature away forgets its body; one left in an unloaded chunk keeps it.
        boolean somewhere = one.isAdopted()
                ? one.body() != null
                : summoner.out(PlayerId.of(one.owner()), one.summonId()).stream()
                        .anyMatch(out -> one.id().equals(out.record()));
        return new Whereabouts(somewhere ? Whereabouts.State.UNLOADED : Whereabouts.State.AWAY, null);
    }

    // The body of a creature that is out and loaded.
    private Optional<UUID> here(Individual one) {
        if (one.isAdopted()) {
            return wild.loaded(one.body()) ? Optional.of(one.body()) : Optional.empty();
        }
        return summoner.out(PlayerId.of(one.owner()), one.summonId()).stream()
                .filter(out -> one.id().equals(out.record()) && out.present())
                .map(Summoner.Out::body)
                .findFirst();
    }

    @Override
    public Result<Individual> name(PlayerId owner, String summonId, String name) {
        if (owner == null) {
            return noRecord();
        }
        Summon summon = summonId == null ? null : summons.get(summonId);
        if (summon == null) {
            return Result.failure(unknown(summonId).error());
        }
        Optional<String> clean = Individual.clean(name);
        if (clean.isEmpty()) {
            return badName();
        }
        int[] full = {0};
        Result<Individual> answer = alone(owner, turn -> {
            Individual made;
            int free;
            synchronized (this) {
                free = known(turn, owner).owned().getOrDefault(summon.id(), 0)
                        - (int) of(owner).stream()
                                .filter(individual -> summon.id().equals(individual.summonId()))
                                .count()
                        - lost(owner, summon.id());
                if (free <= 0) {
                    return Result.failure(Error.conflict(
                            "Individual.NoneToName",
                            Text.key("helixcore.refusal.creature_none_to_name", "You have no {name} without a name.")
                                    .with("name", summon.name())));
                }
                if (taken(owner) >= perPlayer.getAsInt()) {
                    return Result.failure(Error.conflict(
                            "Individual.Full",
                            Text.key("helixcore.refusal.creature_full", "No more creatures can be given a name.")));
                }
                Result<Individual> refused = serverFull(full);
                if (refused != null) {
                    return refused;
                }
                made = new Individual(UUID.randomUUID(), owner.value(), summon.id(), clean.get(), null);
                naming++;
                reserve(owner, 1);
            }
            Runnable giveBack = once(() -> {
                naming--;
                reserve(owner, -1);
            });
            boolean saved = false;
            try {
                saved = save(made, giveBack);
            } finally {
                synchronized (this) {
                    giveBack.run();
                }
            }
            if (!saved) {
                return notSaved();
            }
            // A name takes one of the owned ones, so one unnamed body too many goes back.
            List<Summoner.Out> unnamed = summoner.out(owner, summon.id()).stream()
                    .filter(body -> body.record() == null)
                    .toList();
            if (unnamed.size() >= free) {
                unnamed.stream()
                        .filter(body -> !body.present())
                        .findFirst()
                        .or(() -> unnamed.stream().findFirst())
                        .ifPresent(body -> summoner.dismiss(owner, body.body()));
            }
            turn.news = new IndividualsApi.Change(IndividualsApi.Change.Kind.MADE, made);
            return Result.success(made);
        });
        sayFull(full[0]);
        return answer;
    }

    @Override
    public Result<Individual> rename(PlayerId owner, UUID id, String name) {
        if (owner == null) {
            return noRecord();
        }
        return handling(owner, id, (turn, found) -> {
            Optional<String> clean = Individual.clean(name);
            return clean.isEmpty() ? badName() : renamed(turn, found, clean.get());
        });
    }

    @Override
    public Result<Individual> resetName(UUID id) {
        String lost = find(id).map(Individual::name).orElse(null);
        Result<Individual> done = takeName(id, null);
        if (done.isSuccess() && lost != null) {
            String caller = StackWalker.getInstance()
                    .walk(frames -> frames.map(StackWalker.StackFrame::getClassName)
                            .filter(name -> !name.equals(SummonService.class.getName()))
                            .findFirst())
                    .orElse("unknown code");
            log.accept("The name " + lost + " of creature " + id + " of "
                    + done.value().owner() + " was taken away by " + caller);
        }
        return done;
    }

    private volatile java.util.function.Consumer<String> log = line -> {};
    private boolean saidFull;

    private volatile WildCreatures wild;
    private volatile Predicate<UUID> taken = body -> false;
    private volatile Predicate<UUID> players = body -> false;

    /** Which bodies are a player's; a cleanup is told to leave them. */
    public void players(Predicate<UUID> players) {
        this.players = Guard.notNull(players, "players");
    }
    // Bodies being adopted right now, so that two calls do not make two records of one.
    private final Set<UUID> adopting = new HashSet<>();
    // Of those, the ones that died before their record was there to hear of it.
    private final Set<UUID> fallen = new HashSet<>();

    /**
     * @param wild the game's side of adopted creatures
     * @param taken bodies that are something else already, such as a townsperson or a rival
     */
    public void wild(WildCreatures wild, Predicate<UUID> taken) {
        this.wild = wild;
        this.taken = taken;
    }

    /**
     * Gives the townsperson living in this body their record. Whoever replaces one who died, or a body that was lost,
     * is the same person: their record moves to the new body.
     */
    public void townsperson(String resident, String role, String world, UUID body) {
        townsperson(resident, role, world, body, null);
    }

    /** A name too long for a creature's is left out: the game's default shows. */
    public void townsperson(String resident, String role, String world, UUID body, String name) {
        if (individuals == null) {
            return;
        }
        UUID id = townspersonId(resident);
        String shown = Individual.clean(name).orElse(null);
        if (individuals.broken().containsKey(id)) {
            return;
        }
        Individual known = find(id).orElse(null);
        if (known != null && body.equals(known.body())) {
            if (!Objects.equals(shown, known.name())) {
                claimed(id, () -> renamedResident(known.named(shown)));
            }
            return;
        }
        claimed(id, () -> lodge(id, resident, role, world, body, shown));
    }

    private Result<Individual> lodge(UUID id, String resident, String role, String world, UUID body, String name) {
        if (find(id).isPresent()) {
            return rehome(id, role, world, body, name);
        }
        synchronized (this) {
            if (!hold(List.of(id))) {
                return noRecord();
            }
        }
        Individual made = new Individual(
                id,
                null,
                null,
                name,
                body,
                null,
                role,
                world,
                null,
                null,
                null,
                null,
                Map.of(Individual.TOWNSPERSON, resident),
                0,
                null,
                null,
                null);
        if (!save(made, () -> unhold(id))) {
            unhold(id);
            return notSaved();
        }
        if (wild != null) {
            wild.claim(body, id);
        }
        tell(new IndividualsApi.Change(IndividualsApi.Change.Kind.MADE, made));
        return Result.success(made);
    }

    private Result<Individual> renamedResident(Individual next) {
        if (!save(next)) {
            return notSaved();
        }
        if (wild != null) {
            wild.claim(next.body(), next.id());
        }
        tell(new IndividualsApi.Change(IndividualsApi.Change.Kind.CHANGED, next));
        return Result.success(next);
    }

    public Optional<Individual> townspersonRecord(String resident) {
        return find(townspersonId(resident));
    }

    /** Their home is gone: the record waits, with no body, for their next one. */
    public void unhoused(String resident) {
        find(townspersonId(resident)).filter(found -> found.body() != null).ifPresent(found -> save(found.unhoused()));
    }

    private static UUID townspersonId(String resident) {
        return UUID.nameUUIDFromBytes(("resident/" + resident).getBytes(StandardCharsets.UTF_8));
    }

    // Not save(): that keeps the dead dead unless revived, and a townsperson who comes back still drops loot.
    private Result<Individual> rehome(UUID id, String role, String world, UUID body, String name) {
        Individual known;
        Individual next;
        synchronized (files) {
            synchronized (this) {
                known = records.get(id);
                next = withoutReleased(known.housed(body, role, world).named(name));
            }
            if (!individuals.save(next)) {
                return notSaved();
            }
            synchronized (this) {
                records.remove(id);
                bodyRecords.remove(known.body());
                put(next);
            }
            gone(known.body());
        }
        if (wild != null) {
            wild.claim(body, id);
        }
        tell(new IndividualsApi.Change(
                known.diedAt() == null ? IndividualsApi.Change.Kind.CHANGED : IndividualsApi.Change.Kind.REVIVED,
                next));
        return Result.success(next);
    }

    /** What to do with a body of an adopted creature that loads. */
    public enum Fate {
        /** It is the record's body: mark it if it is not marked. */
        KEEP,
        REMOVE,
        /** Its record is gone: it stays, without our mark. */
        FREE,
        NONE
    }

    /**
     * @param record what the body's mark says; null when it has no mark
     */
    public synchronized Fate adoptedArrived(UUID body, UUID record, String world) {
        return adoptedArrived(body, record, world, false);
    }

    // Bodies left in the world because their record cannot be read; a cleanup must leave them too.
    private final java.util.Set<UUID> unread = new java.util.HashSet<>();

    /**
     * @param member whether the body's mark says it belongs to a camp
     */
    public synchronized Fate adoptedArrived(UUID body, UUID record, String world, boolean member) {
        if (individuals == null) {
            return Fate.NONE;
        }
        if (record != null && individuals.broken().containsKey(record)) {
            unread.add(body);
            return Fate.NONE;
        }
        Individual found = records.get(record != null ? record : bodyRecords.get(body));
        if (found == null || !found.isAdopted()) {
            if (record == null) {
                return Fate.NONE;
            }
            // A member's body with no record goes, but only when every record was seen.
            if (!member) {
                return Fate.FREE;
            }
            if (individuals.whole()) {
                return Fate.REMOVE;
            }
            unread.add(body);
            return Fate.NONE;
        }
        if (!body.equals(found.body()) || found.diedAt() != null) {
            return Fate.REMOVE;
        }
        if (found.world() != null && !found.world().equals(world)) {
            // The same id in another world is a copy; an unmarked one is not ours to remove.
            return record == null ? Fate.NONE : Fate.REMOVE;
        }
        return Fate.KEEP;
    }

    /**
     * The game gave a live body another role, as taming or growing up does. A camp's member keeps its camp's, and
     * {@code Empty_Role} is only what a ridden creature wears.
     */
    public synchronized void adoptedRole(UUID body, String role) {
        Individual found = records.get(bodyRecords.get(body));
        if (found != null
                && found.isAdopted()
                && found.camp() == null
                && !"Empty_Role".equals(role)
                && !role.equals(found.role())) {
            records.put(found.id(), found.as(role));
            unwritten.add(found.id());
            written.remove(found.id());
        }
    }

    /** The record whose live body this is. */
    public synchronized Optional<Individual> recordOf(UUID body) {
        return Optional.ofNullable(records.get(bodyRecords.get(body)));
    }

    /** The live body went to another world. */
    public synchronized void adoptedMoved(UUID body, String world) {
        Individual found = records.get(bodyRecords.get(body));
        if (found != null && found.isAdopted() && !world.equals(found.world())) {
            records.put(found.id(), found.at(body, world));
            unwritten.add(found.id());
            written.remove(found.id());
        }
    }

    /** A live body arrived from another world, and may be one the record has since replaced. */
    public synchronized Fate adoptedChangedWorld(UUID body, UUID record, String world) {
        return adoptedChangedWorld(body, record, world, false);
    }

    public synchronized Fate adoptedChangedWorld(UUID body, UUID record, String world, boolean member) {
        adoptedMoved(body, world);
        return adoptedArrived(body, record, world, member);
    }

    @Override
    public boolean mayRide(PlayerId rider, UUID body) {
        return ride(rider, body) == Ride.YES;
    }

    /** Whether they may ride it, and if not, why. */
    public Ride ride(PlayerId rider, UUID body) {
        if (unread(body)) {
            unrideable("record");
            return Ride.UNREADABLE;
        }
        Optional<PlayerId> by = summoner.owner(body);
        if (by.isPresent()) {
            return by.get().equals(rider) ? Ride.YES : Ride.STRANGER;
        }
        Individual found;
        GroupService asked;
        synchronized (this) {
            found = records.get(bodyRecords.get(body));
            asked = groups;
        }
        if (found == null || !found.isAdopted() || found.camp() != null || found.unowned()) {
            return Ride.YES;
        }
        String group = found.group();
        if (group == null) {
            return rider.value().equals(found.owner()) ? trusting(rider, body, found.role()) : Ride.STRANGER;
        }
        Optional<Group> known = asked == null ? Optional.empty() : asked.find(group);
        if (known.isEmpty() && (asked == null || !asked.gone(group))) {
            unrideable("group");
        }
        return known.map(one -> one.ranks().containsKey(rider.value())).orElse(false)
                ? trusting(rider, body, found.role())
                : Ride.STRANGER;
    }

    private Ride trusting(PlayerId rider, UUID body, String role) {
        if (!trustOn.getAsBoolean()) {
            return Ride.YES;
        }
        if (!remembers.test(role)) {
            if (saidUnrideable.add("kind#" + role)) {
                log.accept("Riding asks no trust of " + role + ", as that kind remembers nobody");
            }
            return Ride.YES;
        }
        Optional<Feeling> felt = feels.apply(body, rider);
        if (felt.isEmpty()) {
            if (saidUnrideable.add("familiarity")) {
                log.accept("Not letting a rider on a creature whose familiarity cannot be read");
            }
            return Ride.UNREADABLE;
        }
        if (felt.get().hostile()) {
            return Ride.HOSTILE;
        }
        return felt.get().familiarity() < TRUSTED ? Ride.UNFAMILIAR : Ride.YES;
    }

    public enum Ride {
        YES,
        STRANGER,
        UNFAMILIAR,
        HOSTILE,
        UNREADABLE
    }

    /** What a creature feels about one player. */
    public record Feeling(double familiarity, boolean hostile) {}

    private static final double TRUSTED = 0.5;
    private static final Duration TOLD_EVERY = Duration.ofSeconds(10);

    private volatile BooleanSupplier trustOn = () -> false;
    private volatile java.util.function.Predicate<String> remembers = role -> false;
    private volatile java.util.function.BiFunction<UUID, PlayerId, Optional<Feeling>> feels =
            (body, rider) -> Optional.empty();
    private final Map<PlayerId, Instant> toldRider = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * @param on whether riding asks for trust
     * @param remembers whether a kind of creature remembers players
     * @param feels what a living body feels about a player; empty while its memory is not at hand
     */
    public void trust(
            BooleanSupplier on,
            java.util.function.Predicate<String> remembers,
            java.util.function.BiFunction<UUID, PlayerId, Optional<Feeling>> feels) {
        this.trustOn = on;
        this.remembers = remembers;
        this.feels = feels;
    }

    /** Why a rider is put down, to tell them; empty when nothing is to be said, or was said a moment ago. */
    public Optional<Text> dismissal(PlayerId rider, Ride ride) {
        Text why = switch (ride) {
            case UNFAMILIAR ->
                Text.key("helixcore.ride.unfamiliar", "It does not know you well enough to let you ride it.");
            case HOSTILE -> Text.key("helixcore.ride.hostile", "It is hostile to you and will not let you ride it.");
            case UNREADABLE ->
                Text.key("helixcore.ride.unreadable", "How well it knows you cannot be read, so you cannot ride it.");
            case STRANGER ->
                Text.key("helixcore.ride.stranger", "This creature belongs to someone else, so you cannot ride it.");
            case YES -> null;
        };
        Instant now = clock.instant();
        Instant last = why == null ? null : toldRider.get(rider);
        if (why == null || last != null && now.isBefore(last.plus(TOLD_EVERY))) {
            return Optional.empty();
        }
        toldRider.put(rider, now);
        return Optional.of(why);
    }

    private final Set<String> saidUnrideable = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private void unrideable(String what) {
        if (saidUnrideable.add(what)) {
            log.accept("Not letting anyone ride a creature whose " + what + " cannot be read");
        }
    }

    /** A body died. Only an adopted creature remembers it: what that means for it is not decided here. */
    public void died(UUID body) {
        Individual dead;
        Executor on;
        stances.gone(body);
        synchronized (this) {
            Individual found = records.get(bodyRecords.get(body));
            if (found == null && adopting.contains(body)) {
                fallen.add(body);
            }
            if (found == null || !found.isAdopted() || found.diedAt() != null) {
                return;
            }
            dead = found.died(clock.instant());
            records.put(dead.id(), dead);
            unwritten.add(dead.id());
            written.remove(dead.id());
            on = writer;
        }
        try {
            // Before the next round: the chunk may be saved without the body at any moment.
            on.execute(() -> writeGuarded(dead.id()));
        } catch (RejectedExecutionException e) {
            // The server is stopping, and flush writes it.
        }
        tell(new IndividualsApi.Change(IndividualsApi.Change.Kind.DIED, dead));
    }

    /** The creature as it would be adopted, or why it cannot be. Waits for its world. */
    Result<WildCreatures.Wild> preview(UUID body) {
        Result<WildCreatures.Wild> seen = wild.look(Guard.notNull(body, "body"));
        if (!seen.isSuccess()) {
            return Result.failure(seen.error());
        }
        if (taken.test(body)) {
            return Result.failure(Error.conflict(
                    "Individual.Taken", Text.key("helixcore.refusal.creature_taken", "That one cannot be adopted.")));
        }
        synchronized (this) {
            // A mark names a record: ours, a damaged one, or one that is gone. None of them gets a second.
            if (bodyRecords.containsKey(body) || seen.value().record() != null) {
                return alreadyOne();
            }
        }
        return seen;
    }

    Optional<UUID> lookedAt(PlayerId player) {
        return wild.lookedAt(player);
    }

    List<UUID> near(PlayerId player, double range) {
        return wild.near(player, range);
    }

    private static <T> Result<T> alreadyOne() {
        return Result.failure(Error.conflict(
                "Individual.AlreadyOne",
                Text.key("helixcore.refusal.creature_already_one", "That one already has a record.")));
    }

    @Override
    public Result<Individual> adopt(UUID body, PlayerId owner) {
        return adopting(body, owner, null);
    }

    @Override
    public Result<Individual> adopt(UUID body, PlayerId owner, String kindId) {
        CreatureKind kind = kinds.get(Guard.notNull(kindId, "kindId"));
        if (kind == null) {
            return kindMissing();
        }
        return adopting(body, owner, kind);
    }

    @Override
    public Subscription register(String modId, int priority, CreatureKind kind) {
        Guard.notNull(kind, "kind");
        kindMods.put(kind.id(), modId);
        return kinds.put(modId, priority, kind.id(), kind);
    }

    /** Kinds whose role the game does not have, for the log. */
    public List<String> kindProblems(java.util.function.Predicate<String> hasRole) {
        List<String> problems = new java.util.ArrayList<>();
        for (CreatureKind kind : kinds.values()) {
            if (!hasRole.test(kind.role())) {
                problems.add("The creature kind " + kind.id() + " of " + kindMods.get(kind.id())
                        + " names the NPC role " + kind.role() + ", which the game does not have");
            }
        }
        return problems;
    }

    /** The kind of a creature, while the mod that added it is here. */
    public Optional<CreatureKind> kindOf(Individual found) {
        return Optional.ofNullable(found.kind()).map(kinds::get);
    }

    /** Why nothing that needs its kind can be done with a creature, when the mod that added it is gone. */
    public Optional<Error> withoutKind(Individual found) {
        return found.kind() != null && kinds.get(found.kind()) == null
                ? Optional.of(kindMissing().error())
                : Optional.empty();
    }

    /** Why its owner may not release it; empty when they may. */
    public Optional<Error> heldByKind(Individual found) {
        return kindOf(found)
                .filter(kind -> !kind.ownerMayRelease() && (found.diedAt() == null || kind.returns()))
                .map(kind -> Error.conflict(
                        "Individual.NoRelease",
                        Text.key("helixcore.refusal.creature_kind_kept", "Its kind cannot be released by its owner.")));
    }

    private static <T> Result<T> kindMissing() {
        return refused(
                "Individual.UnknownKind",
                Text.key(
                        "helixcore.refusal.creature_kind_missing",
                        "The mod that added this creature is not installed."));
    }

    private Result<Individual> adopting(UUID body, PlayerId owner, CreatureKind kind) {
        synchronized (this) {
            // Before the look, so that no death falls between it and the record.
            if (!adopting.add(Guard.notNull(body, "body"))) {
                return alreadyOne();
            }
        }
        try {
            return adoptOne(body, owner, kind);
        } finally {
            synchronized (this) {
                adopting.remove(body);
                fallen.remove(body);
            }
        }
    }

    private Result<Individual> adoptOne(UUID body, PlayerId owner, CreatureKind kind) {
        Result<WildCreatures.Wild> seen = preview(body);
        if (!seen.isSuccess()) {
            return Result.failure(seen.error());
        }
        if (kind != null && !kind.role().equals(seen.value().role())) {
            return refused(
                    "Individual.WrongRole",
                    Text.key("helixcore.refusal.creature_kind_role", "That creature cannot be of this kind."));
        }
        String kindId = kind == null ? null : kind.id();
        int[] full = {0};
        Result<Individual> answer = owner == null
                ? adopt(seen.value(), null, kindId, full)
                : alone(owner, turn -> adopt(seen.value(), owner, kindId, full));
        sayFull(full[0]);
        if (answer.isSuccess()) {
            UUID id = answer.value().id();
            wild.claim(body, id);
            tell(new IndividualsApi.Change(IndividualsApi.Change.Kind.MADE, answer.value()));
            boolean died;
            synchronized (this) {
                died = fallen.remove(body);
            }
            if (died) {
                died(body);
            }
            answer = find(id).map(Result::success).orElse(answer);
        }
        return answer;
    }

    private Result<Individual> adopt(WildCreatures.Wild seen, PlayerId owner, String kind, int[] full) {
        Individual made;
        synchronized (this) {
            if (bodyRecords.containsKey(seen.body())) {
                return alreadyOne();
            }
            if (owner != null && taken(owner) >= perPlayer.getAsInt()) {
                return Result.failure(Error.conflict(
                        "Individual.Full",
                        Text.key("helixcore.refusal.creature_full", "No more creatures can be given a name.")));
            }
            Result<Individual> refused = serverFull(full);
            if (refused != null) {
                return refused;
            }
            made = Individual.adopted(
                            UUID.randomUUID(),
                            owner == null ? null : owner.value(),
                            seen.role(),
                            seen.lived(),
                            seen.body(),
                            seen.world())
                    .of(kind);
            if (seen.barren()) {
                // Releasing and adopting again must not bring its loot back.
                made = made.revived(seen.body()).at(seen.body(), seen.world());
            }
            naming++;
            reserve(owner, 1);
        }
        Runnable free = once(() -> {
            naming--;
            reserve(owner, -1);
        });
        try {
            return save(made, free) ? Result.success(made) : notSaved();
        } finally {
            synchronized (this) {
                free.run();
            }
        }
    }

    // With the monitor held: the refusal when the server holds all it may, else null.
    private <T> Result<T> serverFull(int[] say) {
        int most = perServer.getAsInt();
        if (records.size() + damaged().records() + naming < most) {
            saidFull = false;
            return null;
        }
        say[0] = saidFull ? 0 : most;
        saidFull = true;
        return Result.failure(Error.conflict(
                "Individual.Full",
                Text.key(
                                "helixcore.refusal.creature_server_full",
                                "This server has reached its limit of {limit} named creatures, so no more can be given a name.")
                        .with("limit", most)));
    }

    private void sayFull(int most) {
        if (most > 0) {
            log.accept("The server has reached its limit of " + most
                    + " named creatures: nobody can name another until one is released or the setting is raised");
        }
    }

    @Override
    public Result<Individual> releaseUnowned(UUID id) {
        if (isTownsperson(id)) {
            return townsperson();
        }
        return claimed(id, () -> deleteUnowned(id));
    }

    private Result<Individual> deleteUnowned(UUID id) {
        Individual found;
        synchronized (files) {
            synchronized (this) {
                found = records.get(id);
            }
            if (found == null || !found.unowned()) {
                return noRecord();
            }
            Result<Individual> moving = creatureMoving(id);
            if (moving != null) {
                return moving;
            }
            if (!individuals.delete(id)) {
                return notSaved();
            }
            found = drop(id);
        }
        letGo(found);
        tell(new IndividualsApi.Change(IndividualsApi.Change.Kind.ENDED, found));
        return Result.success(found);
    }

    // Ids held for a camp's members until their records are made; each counts as one creature on its way.
    private final Set<UUID> settling = new HashSet<>();

    @Override
    public synchronized Optional<List<UUID>> reserve(int count) {
        List<UUID> ids = Stream.generate(UUID::randomUUID).limit(count).toList();
        return hold(ids) ? Optional.of(ids) : Optional.empty();
    }

    // With the monitor held: all of them or none.
    private boolean hold(List<UUID> ids) {
        if (records.size() + damaged().records() + naming + ids.size() > perServer.getAsInt()) {
            return false;
        }
        settling.addAll(ids);
        naming += ids.size();
        return true;
    }

    @Override
    public synchronized void release(List<UUID> ids) {
        ids.forEach(this::unhold);
    }

    private synchronized void unhold(UUID id) {
        if (settling.remove(id)) {
            naming--;
        }
    }

    @Override
    public boolean settle(List<UUID> ids, Camp camp) {
        List<UUID> missing;
        synchronized (this) {
            missing = ids.stream().filter(id -> !records.containsKey(id)).toList();
            // After a restart nothing is held yet.
            List<UUID> unheld =
                    missing.stream().filter(id -> !settling.contains(id)).toList();
            if (!unheld.isEmpty() && !hold(unheld)) {
                return false;
            }
        }
        for (UUID id : missing) {
            Individual made = Individual.settled(
                    id, camp.id(), TribeRules.MEMBER_ROLE, camp.centre().world());
            if (!save(made, () -> unhold(id))) {
                return false;
            }
            tell(new IndividualsApi.Change(IndividualsApi.Change.Kind.MADE, made));
        }
        return true;
    }

    @Override
    public Optional<UUID> wanderer(BlockSpot centre, String role, int radius) {
        return wild.wanderers(centre, role, radius).stream()
                .filter(body -> !taken(body) && answererOf(body).isEmpty())
                .filter(body -> preview(body).isSuccess())
                .findFirst();
    }

    private synchronized boolean taken(UUID body) {
        return bodyRecords.containsKey(body) || adopting.contains(body);
    }

    @Override
    public boolean settle(UUID id, Camp camp, UUID body) {
        // Its own role, so that the camp does not take it for a body to be replaced.
        Result<WildCreatures.Wild> seen = preview(body);
        if (!seen.isSuccess()) {
            return false;
        }
        synchronized (this) {
            if (records.containsKey(id)) {
                return true;
            }
            if (taken(body) || !hold(List.of(id))) {
                return false;
            }
        }
        Individual made = Individual.settled(
                        id, camp.id(), seen.value().role(), camp.centre().world())
                .at(body, camp.centre().world())
                .living(seen.value().lived());
        if (!save(made, () -> unhold(id))) {
            unhold(id);
            return false;
        }
        wild.enlist(body, id);
        tell(new IndividualsApi.Change(IndividualsApi.Change.Kind.MADE, made));
        return true;
    }

    @Override
    public boolean delete(List<UUID> ids) {
        boolean all = true;
        for (UUID id : ids) {
            all &= claimed(id, () -> deleteMember(id)).isSuccess();
        }
        return all;
    }

    private Result<Boolean> deleteMember(UUID id) {
        Individual found;
        synchronized (files) {
            synchronized (this) {
                found = records.get(id);
            }
            if (found != null && found.camp() == null) {
                return Result.success(false);
            }
            // Also without a record: a damaged file is not deleted, and the camp waits for it.
            if (!individuals.delete(id)) {
                return notSaved();
            }
            found = drop(id);
        }
        unhold(id);
        if (found != null) {
            if (found.body() != null && found.diedAt() == null) {
                wild.remove(found.body());
            }
            tell(new IndividualsApi.Change(IndividualsApi.Change.Kind.ENDED, found));
        }
        return Result.success(true);
    }

    @Override
    public synchronized List<UUID> dead(UUID camp) {
        return records.values().stream()
                .filter(found -> camp.equals(found.camp()) && found.diedAt() != null)
                .map(Individual::id)
                .toList();
    }

    /** Whether this body is a member of a tribe camp. */
    public synchronized boolean isMember(UUID body) {
        Individual found = records.get(bodyRecords.get(body));
        return found != null && found.camp() != null;
    }

    @Override
    public Optional<Settlers.Of> member(UUID body) {
        return Optional.ofNullable(members.get(body));
    }

    @Override
    public boolean answeredFor(UUID body) {
        return answererOf(body).isPresent();
    }

    @Override
    public boolean near(List<UUID> members, PlayerId player, double reach) {
        return wild.around(player, reach)
                .map(around -> members.stream()
                        .map(this::find)
                        .flatMap(Optional::stream)
                        .anyMatch(member -> member.diedAt() == null && around.contains(member.body())))
                .orElse(true);
    }

    @Override
    public void aim(UUID member, UUID target) {
        find(member).map(Individual::body).ifPresent(body -> wild.aim(body, target));
    }

    @Override
    public void calm(UUID member, UUID target) {
        find(member).map(Individual::body).ifPresent(body -> wild.calm(body, target));
    }

    // A body that is not loaded may only be late: it is made again once asked for this long without a break.
    private static final Duration LOST_AFTER = Duration.ofSeconds(30);

    private record Missing(Instant since, Instant asked) {}

    private final Map<UUID, Missing> missing = new HashMap<>();

    /**
     * Gives a camp member its one body, the record naming it first. Ask only while the camp's land is loaded, and
     * again every few seconds. Waits for the world, so hold no lock.
     *
     * @return whether it has a body in the world now
     */
    @Override
    public boolean embody(UUID id, BlockSpot home) {
        return embody(id, home, null);
    }

    @Override
    public boolean embody(UUID id, BlockSpot home, String role) {
        Result<Boolean> answer = claimed(id, () -> Result.success(embodied(id, home, role)));
        return answer.isSuccess() && answer.value();
    }

    private boolean embodied(UUID id, BlockSpot home, String role) {
        Individual found = find(id).orElse(null);
        if (found == null || found.camp() == null || found.diedAt() != null) {
            return false;
        }
        boolean other = role != null && !role.equals(found.role());
        if (wild.loaded(found.body())) {
            if (!other) {
                wild.home(found.body(), home);
                synchronized (this) {
                    missing.remove(id);
                }
                return true;
            }
        } else if (found.body() != null && !lost(id)) {
            return false;
        }
        UUID body = UUID.randomUUID();
        Individual next = other ? found.as(role) : found;
        if (!save(next.at(body, home.world()))) {
            return false;
        }
        // The record names the new body first, so the old one is nobody's should the server stop here.
        if (other && wild.loaded(found.body())) {
            wild.remove(found.body());
        }
        return wild.stand(body, id, next.role(), home);
    }

    private synchronized boolean lost(UUID id) {
        Instant now = clock.instant();
        Missing last = missing.get(id);
        Instant since =
                last == null || Duration.between(last.asked(), now).compareTo(LOST_AFTER) > 0 ? now : last.since();
        if (Duration.between(since, now).compareTo(LOST_AFTER) < 0) {
            missing.put(id, new Missing(since, now));
            return false;
        }
        missing.remove(id);
        return true;
    }

    // With the files lock held, after the file is gone.
    private synchronized Individual drop(UUID id) {
        missing.remove(id);
        Individual gone = records.remove(id);
        if (gone != null) {
            bodyRecords.remove(gone.body());
            end(gone.body());
            if (gone.body() != null) {
                members.remove(gone.body());
            }
        }
        unwritten.remove(id);
        written.remove(id);
        return gone;
    }

    // An adopted creature's body stays in the world and takes back what its record held.
    private void letGo(Individual gone) {
        if (gone.body() != null && gone.diedAt() == null) {
            wild.release(gone.body(), gone.lived());
        }
    }

    private static <T> Result<T> campMember() {
        return refused(
                "Individual.CampMember",
                Text.key("helixcore.refusal.creature_camp_member", "It lives in a tribe camp."));
    }

    private static <T> Result<T> isDead() {
        return Result.failure(Error.conflict(
                "Individual.Dead",
                Text.key(
                        "helixcore.refusal.creature_dead",
                        "It died, so it cannot be called. Nothing is lost: its record is kept.")));
    }

    private final List<IndividualsApi.Rule> rules = new CopyOnWriteArrayList<>();
    private final Entries<CreatureKind> kinds;
    private final Map<String, String> kindMods = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile ToIntBiFunction<PlayerId, String> held = (player, item) -> 0;
    private volatile BiPredicate<PlayerId, ItemCost> take = (player, cost) -> false;
    private volatile Supplier<Duration> wait = () -> Duration.ofMinutes(10);
    private volatile Supplier<Optional<ItemCost>> price = Optional::empty;

    /** What players pay to bring a dead creature back, and how long after its death they may. */
    public void revival(
            ToIntBiFunction<PlayerId, String> held,
            BiPredicate<PlayerId, ItemCost> take,
            Supplier<Duration> wait,
            Supplier<Optional<ItemCost>> price) {
        this.held = held;
        this.take = take;
        this.wait = wait;
        this.price = price;
    }

    @Override
    public Subscription reviving(IndividualsApi.Rule rule) {
        Guard.notNull(rule, "rule");
        rules.add(rule);
        return () -> rules.remove(rule);
    }

    @Override
    public Result<IndividualsApi.Terms> terms(UUID id) {
        return find(id).map(this::termsOf).orElseGet(SummonService::noRecord);
    }

    // Mods are asked with no lock of ours held.
    private Result<IndividualsApi.Terms> termsOf(Individual dead) {
        Optional<Error> gone = withoutKind(dead);
        if (gone.isPresent()) {
            return Result.failure(gone.get());
        }
        CreatureKind kind = kindOf(dead).orElse(null);
        if (kind != null && !kind.returns()) {
            return refused(
                    "Individual.NoReturn",
                    Text.key("helixcore.refusal.creature_kind_stays_dead", "Its kind does not come back from death."));
        }
        IndividualsApi.Terms terms = new IndividualsApi.Terms(
                kind != null && kind.returnAfter() != null ? kind.returnAfter() : wait.get(),
                price.get().orElse(null));
        for (IndividualsApi.Rule rule : rules) {
            try {
                Result<IndividualsApi.Terms> said = rule.terms(dead, terms);
                if (!said.isSuccess()) {
                    return said;
                }
                terms = Guard.notNull(said.value(), "terms");
            } catch (RuntimeException | LinkageError e) {
                errors.accept("A mod failed while saying what reviving a creature needs", e);
                return refused(
                        "Individual.ReviveRefused",
                        Text.key(
                                "helixcore.refusal.creature_revive_unchecked",
                                "That could not be checked, so nothing was done."));
            }
        }
        return Result.success(terms);
    }

    public synchronized boolean revivedBefore(UUID record) {
        Individual found = records.get(record);
        return found != null && found.revivals() > 0;
    }

    /** Whether this body is of a creature that was revived: it leaves no loot behind. */
    public synchronized boolean dropsNothing(UUID body) {
        Individual found = records.get(bodyRecords.get(body));
        return found != null && found.revivals() > 0;
    }

    /**
     * For its owner, or a member of its group who may: takes the price and calls it. The terms are asked again, so
     * what was shown is the caller's to compare.
     */
    public Result<Individual> revive(PlayerId actor, UUID id) {
        return handling(actor, id, (turn, found) -> {
            if (found.diedAt() == null) {
                return isAlive();
            }
            Result<IndividualsApi.Terms> terms = termsOf(found);
            if (!terms.isSuccess()) {
                return Result.failure(terms.error());
            }
            Duration left = Duration.between(
                    clock.instant(), found.diedAt().plus(terms.value().delay()));
            if (left.isPositive()) {
                return refused(
                        "Individual.TooSoon",
                        Text.key("helixcore.refusal.creature_too_soon", "It can be revived in {minutes} minutes.")
                                .with("minutes", (left.toSeconds() + 59) / 60));
            }
            ItemCost cost = terms.value().cost();
            return back(turn, found, actor, cost);
        });
    }

    @Override
    public Result<Individual> revive(UUID id) {
        return revive(id, null);
    }

    /**
     * For admins and mods: at once and for nothing.
     *
     * @param beside who it appears beside when nobody owns it; null to leave it away
     */
    public Result<Individual> revive(UUID id, PlayerId beside) {
        return unturned(turn -> claimed(id, () -> {
            Individual found = find(id).orElse(null);
            if (found == null) {
                return noRecord();
            }
            if (found.isTownsperson()) {
                return townsperson();
            }
            if (found.camp() != null) {
                return campMember();
            }
            Optional<Error> gone = withoutKind(found);
            if (gone.isPresent()) {
                return Result.failure(gone.get());
            }
            if (found.diedAt() == null) {
                return isAlive();
            }
            return back(turn, found, found.unowned() ? beside : null, null);
        }));
    }

    // With the record claimed. Saved as alive before anything is taken, so a crash never takes for nothing.
    private Result<Individual> back(Turn turn, Individual dead, PlayerId beside, ItemCost cost) {
        String group = dead.group();
        PlayerId owner = group != null || dead.owner() == null ? null : PlayerId.of(dead.owner());
        Object place = group != null ? group : owner;
        synchronized (this) {
            boolean full = group != null ? !room(group, 1) : owner != null && taken(owner) >= perPlayer.getAsInt();
            if (full) {
                return refused(
                        "Individual.Full",
                        Text.key(
                                "helixcore.refusal.creature_revive_full",
                                "Its owner is at the limit of creatures, so it cannot be revived."));
            }
            reserve(place, 1);
        }
        Runnable free = once(() -> reserve(place, -1));
        Individual next;
        try {
            if (cost != null && held.applyAsInt(beside, cost.itemId()) < cost.count()) {
                return cannotPay(cost);
            }
            next = dead.revived(UUID.randomUUID());
            if (!save(next, free)) {
                return notSaved();
            }
        } finally {
            synchronized (this) {
                free.run();
            }
        }
        if (cost != null && !take.test(beside, cost)) {
            if (!save(dead)) {
                log.accept("Creature " + dead.id() + " stays revived without payment: it could not be saved as dead");
            }
            return cannotPay(cost);
        }
        if (dead.body() != null) {
            wild.remove(dead.body());
        }
        if (beside != null && !appear(turn, beside, next)) {
            log.accept("Revived creature " + next.id() + " did not appear; it is away");
        } else if (beside == null) {
            stayAway(next);
        }
        Individual now = find(next.id()).orElse(next);
        turn.news = new IndividualsApi.Change(IndividualsApi.Change.Kind.REVIVED, now);
        return Result.success(now);
    }

    // Makes the body the record names; on failure the record is left with none out.
    private boolean appear(Turn turn, PlayerId owner, Individual next) {
        Optional<String> world =
                wild.spawn(owner, next.body(), next.id(), next.role(), next.name(), () -> !cancelled(turn));
        if (world.isEmpty()) {
            stayAway(next);
            return false;
        }
        adoptedMoved(next.body(), world.get());
        return true;
    }

    private void stayAway(Individual next) {
        if (!save(next.at(null, null))) {
            log.accept("Could not record that creature " + next.id() + " is away");
        }
    }

    private static <T> Result<T> isAlive() {
        return refused("Individual.NotDead", Text.key("helixcore.refusal.creature_not_dead", "It is not dead."));
    }

    private static <T> Result<T> cannotPay(ItemCost cost) {
        return refused(
                "Individual.CannotPay",
                Text.key("helixcore.refusal.creature_cannot_pay", "You need {count} {item}.")
                        .with("count", cost.count(), "item", cost.itemId()));
    }

    private Result<Individual> callAdopted(Turn turn, PlayerId owner, Individual found) {
        if (found.diedAt() != null) {
            return isDead();
        }
        if (wild.loaded(found.body())) {
            return Result.failure(Error.conflict(
                    "Individual.AlreadyOut", Text.key("helixcore.refusal.creature_out", "It is already out.")));
        }
        Error soon = tooSoon(found.id());
        if (soon != null) {
            return Result.failure(soon);
        }
        // A body left unloaded somewhere removes itself when it loads, as it is no longer the record's.
        Individual next = found.at(UUID.randomUUID(), null);
        if (!save(next)) {
            return notSaved();
        }
        // The old body may have died while that was written.
        if (find(next.id()).map(Individual::diedAt).isPresent()) {
            return isDead();
        }
        // It may have loaded while that was written, when it was still the record's body.
        if (found.body() != null) {
            wild.remove(found.body());
        }
        if (!appear(turn, owner, next)) {
            return Result.failure(
                    cannotSpawn(next.name() == null ? next.role() : next.name()).error());
        }
        called.put(next.id(), clock.instant());
        Individual out = find(next.id()).orElse(next);
        turn.news = new IndividualsApi.Change(IndividualsApi.Change.Kind.CHANGED, out);
        return Result.success(out);
    }

    private synchronized boolean cancelled(Turn turn) {
        return turn.cancelled;
    }

    private Result<Individual> sendAdoptedAway(Individual found) {
        if (found.body() == null || found.diedAt() != null) {
            return Result.success(found);
        }
        Individual away = found.at(null, null);
        if (!save(away)) {
            return notSaved();
        }
        if (gearPowers != null) {
            gearPowers.bodyLeft(found.body());
        }
        wild.remove(found.body());
        return Result.success(away);
    }

    /** Records what was changed through the API. */
    public void log(java.util.function.Consumer<String> log) {
        this.log = log;
    }

    private static Result<Individual> changed() {
        return Result.failure(Error.conflict(
                CHANGED, Text.key("helixcore.creature.name_changed", "The name changed meanwhile. Look again.")));
    }

    // For the admin's own path, which logs who the admin is. With a confirmed name, only that one is taken.
    Result<Individual> takeName(UUID id, String confirmed) {
        Individual known = find(id).orElse(null);
        if (known == null) {
            return noRecord();
        }
        if (known.isTownsperson()) {
            return townsperson();
        }
        Function<Turn, Result<Individual>> take = turn -> claimed(id, () -> {
            Individual found = find(id).orElse(null);
            if (found == null) {
                return noRecord();
            }
            return confirmed == null || confirmed.equals(found.name()) ? renamed(turn, found, null) : changed();
        });
        if (known.owner() != null) {
            return alone(PlayerId.of(known.owner()), take);
        }
        return unturned(take);
    }

    @Override
    public Result<Individual> call(PlayerId owner, UUID id) {
        return handling(owner, id, (turn, found) -> {
            Optional<Error> gone = withoutKind(found);
            if (gone.isPresent()) {
                return Result.failure(gone.get());
            }
            return found.isAdopted() ? callAdopted(turn, owner, found) : callRecord(turn, owner, id);
        });
    }

    private Result<Individual> callRecord(Turn turn, PlayerId owner, UUID id) {
        Summon summon;
        Individual next;
        List<Summoner.Out> mine;
        Summoner.Out replaced = null;
        synchronized (this) {
            // Only a summon gets here, and it has a player for an owner.
            Individual found = records.get(id);
            if (found == null || !owner.value().equals(found.owner())) {
                return noRecord();
            }
            summon = found.isAdopted() ? null : summons.get(found.summonId());
            if (summon == null) {
                return Result.failure(unknown(found.summonId()).error());
            }
            List<Summoner.Out> out = summoner.out(owner, summon.id());
            mine = out.stream().filter(body -> id.equals(body.record())).toList();
            if (mine.stream().anyMatch(Summoner.Out::present)) {
                return Result.failure(Error.conflict(
                        "Individual.AlreadyOut", Text.key("helixcore.refusal.creature_out", "It is already out.")));
            }
            int owned = known(turn, owner).owned().getOrDefault(summon.id(), 0) - lost(owner, summon.id());
            if (mine.isEmpty() && out.size() >= owned) {
                replaced =
                        out.stream().filter(body -> !body.present()).findFirst().orElse(null);
                if (replaced == null) {
                    return Result.failure(notOwned(summon, owned).error());
                }
            }
            Error soon = tooSoon(id);
            if (soon != null) {
                return Result.failure(soon);
            }
            next = found.calling(UUID.randomUUID());
        }
        if (!save(next)) {
            return notSaved();
        }
        mine.forEach(body -> summoner.dismiss(owner, body.body()));
        if (replaced != null) {
            summoner.dismiss(owner, replaced.body());
        }
        if (!spawn(turn, owner, summon, next.body(), id, next.name())) {
            Individual away = next.calling(null);
            if (!save(away)) {
                // The record on disk keeps the body that never was, which nothing reads.
                synchronized (this) {
                    put(away);
                }
            }
            return Result.failure(cannotSpawn(summon.name()).error());
        }
        called.put(id, clock.instant());
        return Result.success(next);
    }

    @Override
    public Result<Individual> order(PlayerId owner, UUID id, Summon.Stance stance) {
        return handling(owner, id, (turn, found) -> {
            if (found.diedAt() != null) {
                return isDead();
            }
            if (found.isAdopted() && stance == Summon.Stance.PROTECT) {
                return Result.failure(Error.conflict(
                        "Individual.CannotProtect",
                        Text.key(
                                "helixcore.refusal.cannot_protect",
                                "An adopted creature does not fight for you, so it cannot guard you.")));
            }
            Optional<UUID> body = here(found);
            if (body.isEmpty()) {
                return Result.failure(Error.conflict(
                        "Individual.NotHere",
                        Text.key("helixcore.refusal.creature_not_here", "It is not out here to hear you.")));
            }
            stances.set(body.get(), owner, stance);
            return Result.success(found);
        });
    }

    @Override
    public Summon.Stance stance(UUID id) {
        return find(id).flatMap(this::here).map(stances::of).orElse(Summon.Stance.NONE);
    }

    public Stances stances() {
        return stances;
    }

    /** How long after calling one creature it can be called again; zero, as it starts, for no wait. */
    public void callWait(java.util.function.Supplier<java.time.Duration> wait) {
        this.callWait = wait;
    }

    private Error tooSoon(UUID id) {
        Instant last = called.get(id);
        if (last == null) {
            return null;
        }
        long left = java.time.Duration.between(clock.instant(), last.plus(callWait.get()))
                .toMillis();
        return left <= 0
                ? null
                : Error.conflict(
                        "Individual.CallWait",
                        Text.key("helixcore.refusal.call_wait", "You can call it again in {seconds} seconds.")
                                .with("seconds", (left + 999) / 1000));
    }

    @Override
    public Result<Individual> sendAway(PlayerId owner, UUID id) {
        return handling(owner, id, (turn, found) -> {
            if (found.isAdopted()) {
                return sendAdoptedAway(found);
            }
            dismissBodies(found);
            return Result.success(found);
        });
    }

    @Override
    public Result<Individual> release(PlayerId owner, UUID id) {
        return release(owner, id, found -> true);
    }

    static final String CHANGED = "Individual.Changed";

    // For a release that was warned about: it happens only while the warning still holds.
    Result<Individual> release(PlayerId owner, UUID id, java.util.function.Predicate<Individual> asWarned) {
        return release(owner, id, asWarned, false);
    }

    // An admin releasing for an owner who is away is not held back by the kind.
    Result<Individual> release(
            PlayerId owner, UUID id, java.util.function.Predicate<Individual> asWarned, boolean admin) {
        return handling(owner, id, (turn, found) -> {
            Optional<Error> held = admin ? Optional.empty() : heldByKind(found);
            if (held.isPresent()) {
                return Result.failure(held.get());
            }
            Result<Individual> moving = creatureMoving(id);
            if (moving != null) {
                return moving;
            }
            if (!asWarned.test(found)) {
                return changed();
            }
            synchronized (files) {
                if (!individuals.delete(id)) {
                    return notSaved();
                }
                drop(id);
            }
            if (found.body() != null && found.diedAt() == null && gearPowers != null) {
                gearPowers.bodyLeft(found.body());
            }
            if (found.isAdopted()) {
                letGo(found);
            } else {
                dismissBodies(found);
            }
            turn.news = new IndividualsApi.Change(IndividualsApi.Change.Kind.ENDED, found);
            tellLeader(owner, found);
            return Result.success(found);
        });
    }

    /** Tells a group's leader that somebody else released one of its creatures. */
    public interface Released {
        void tell(PlayerId leader, PlayerId by, Individual creature);
    }

    private volatile GroupService groups;
    private volatile ContractService contracts;
    /** Puts the creature's gear powers on its body while it is out; null until wired from Main. */
    private volatile CreatureGearPowers gearPowers;
    /** Moves items between a player's bag and a creature's record; null until wired from Main. */
    private volatile GearMoves gearMoves;

    private volatile Released released = (leader, by, creature) -> {};

    /** Wired from Main after the creature gear powers exist. */
    public void gearPowers(CreatureGearPowers next) {
        this.gearPowers = next;
    }
    // The records being changed now: a group's creature has several players who may act on it at once.
    private final Set<UUID> handled = new HashSet<>();

    /** Lets groups own creatures. */
    public void groups(GroupService groups, IntSupplier perGroup, Released released) {
        this.perGroup = perGroup;
        this.released = released;
        this.groups = groups;
    }

    /**
     * @param next how many members the camps that a group befriended have; they count towards its limit
     */
    public void campMembers(java.util.function.ToIntFunction<String> next) {
        campMembers = next;
    }

    /** Whether a group may take this many more creatures. */
    public synchronized boolean room(String groupId, int more) {
        return alive(ofGroup(groupId)) + coming.getOrDefault(groupId, 0) + campMembers.applyAsInt(groupId) + more
                <= perGroup.getAsInt();
    }

    /** Lets gear moves on a creature block what happens to that creature. */
    public void contracts(ContractService next) {
        contracts = Guard.notNull(next, "contracts");
    }

    /** Lets the API and the commands move items between a bag and a creature's record. */
    public void gearMoves(GearMoves next) {
        gearMoves = Guard.notNull(next, "gearMoves");
    }

    /** Tells a player that they were offered a creature. */
    public interface Offered {
        void tell(PlayerId to, PlayerId giver, Individual creature);
    }

    private record Offer(UUID record, IndividualsApi.Recipient to, Instant until) {}

    private static final Duration OFFERED_FOR = Duration.ofSeconds(60);
    private final Map<PlayerId, Offer> offers = new HashMap<>();
    private final Set<UUID> unsettled = new HashSet<>();
    // Creatures on their way into a group, so that two at once do not both take its last place.
    // Places being filled right now, by group id or by player.
    private final Map<Object, Integer> coming = new HashMap<>();
    private volatile IntSupplier perGroup = () -> 200;
    private volatile java.util.function.ToIntFunction<String> campMembers = group -> 0;
    private volatile BiPredicate<PlayerId, PlayerId> ignores = (player, giver) -> false;
    private volatile Offered offered = (to, giver, creature) -> {};

    /**
     * @param ignores whether the first player ignores the second
     */
    public void offers(BiPredicate<PlayerId, PlayerId> ignores, Offered offered) {
        this.ignores = ignores;
        this.offered = offered;
    }

    @Override
    public Result<Individual> give(UUID id, IndividualsApi.Recipient to) {
        Guard.notNull(to, "to");
        if (isTownsperson(id)) {
            return townsperson();
        }
        Function<Turn, Result<Individual>> move = turn -> claimed(id, () -> {
            Individual found = find(id).orElse(null);
            if (found == null) {
                return noRecord();
            }
            Result<Individual> moving = creatureMoving(id);
            if (moving != null) {
                return moving;
            }
            Result<Individual> refused = stays(found, to);
            return refused != null ? refused : moved(turn, found, to);
        });
        return to.player() == null ? unturned(move) : alone(to.player(), move);
    }

    @Override
    public Result<Individual> offer(PlayerId giver, UUID id, IndividualsApi.Recipient to) {
        Guard.notNull(to, "to");
        if (isTownsperson(id)) {
            return townsperson();
        }
        Individual found = owned(giver, id);
        if (found == null) {
            return noRecord();
        }
        if (found.group() != null) {
            return refused(
                    "Individual.GroupOwned",
                    Text.key(
                            "helixcore.refusal.creature_group_owned", "It is the group's: only an admin can move it."));
        }
        Result<Individual> moving = creatureMoving(id);
        if (moving != null) {
            return moving;
        }
        Result<Individual> refused = stays(found, to);
        if (refused != null) {
            return refused;
        }
        if (to.player() == null && to.groupId() == null) {
            return noRecord();
        }
        GroupService asked = groups;
        if (to.groupId() != null
                && (asked == null
                        || !asked.find(to.groupId())
                                .map(group -> group.ranks().containsKey(giver.value()))
                                .orElse(false))) {
            return refused(
                    "Individual.NotMember",
                    Text.key("helixcore.refusal.creature_not_member", "You are not in that group."));
        }
        refused = full(to);
        if (refused != null) {
            return refused;
        }
        synchronized (this) {
            Offer open = offers.get(giver);
            if (open != null && stands(giver, open)) {
                return refused(
                        "Individual.OfferOpen",
                        Text.key(
                                "helixcore.refusal.creature_offer_open",
                                "You already have an offer waiting for an answer."));
            }
            offers.put(giver, new Offer(id, to, clock.instant().plus(OFFERED_FOR)));
        }
        List<PlayerId> told = to.player() != null
                ? List.of(to.player())
                : asked.find(to.groupId()).orElseThrow().members().stream()
                        .map(PlayerId::of)
                        .filter(member -> !member.equals(giver))
                        .filter(member -> asked.may(member, to.groupId(), Group.Permission.CREATURES))
                        .toList();
        told.stream()
                .filter(player -> !ignores.test(player, giver))
                .forEach(player -> news.execute(() -> offered.tell(player, giver, found)));
        return Result.success(found);
    }

    @Override
    public Result<Individual> accept(PlayerId player, PlayerId giver) {
        Guard.notNull(player, "player");
        Offer offer;
        synchronized (this) {
            offer = offers.get(giver);
            if (offer == null || !stands(giver, offer)) {
                return noOffer();
            }
        }
        String group = offer.to().groupId();
        if (group == null ? !player.equals(offer.to().player()) : !member(player, group) || !member(giver, group)) {
            return noOffer();
        }
        if (ignores.test(player, giver)) {
            return noOffer();
        }
        if (group != null) {
            Result<?> allowed = groups.allowed(player, group, Group.Permission.CREATURES);
            if (!allowed.isSuccess()) {
                return Result.failure(allowed.error());
            }
        }
        return alone(
                player,
                turn -> claimed(offer.record(), () -> {
                    Individual found;
                    synchronized (this) {
                        if (offers.get(giver) != offer || !stands(giver, offer)) {
                            return noOffer();
                        }
                        found = records.get(offer.record());
                    }
                    Optional<Error> gone = withoutKind(found);
                    if (gone.isPresent()) {
                        return Result.failure(gone.get());
                    }
                    Result<Individual> moving = creatureMoving(offer.record());
                    if (moving != null) {
                        return moving;
                    }
                    return moved(turn, found, offer.to());
                }));
    }

    private boolean member(PlayerId player, String groupId) {
        GroupService asked = groups;
        return asked != null
                && asked.find(groupId)
                        .map(group -> group.ranks().containsKey(player.value()))
                        .orElse(false);
    }

    // With the monitor held: in time, and the creature is still the giver's and alive.
    private boolean stands(PlayerId giver, Offer offer) {
        Individual found = records.get(offer.record());
        return clock.instant().isBefore(offer.until())
                && found != null
                && found.diedAt() == null
                && giver.value().equals(found.owner());
    }

    // Why this creature cannot go there, whatever the limits; null when it can.
    private Result<Individual> stays(Individual found, IndividualsApi.Recipient to) {
        if (found.camp() != null) {
            return campMember();
        }
        Optional<Error> gone = withoutKind(found);
        if (gone.isPresent()) {
            return Result.failure(gone.get());
        }
        if (!found.isAdopted()) {
            return refused(
                    "Individual.Summon",
                    Text.key(
                            "helixcore.refusal.creature_summon_stays",
                            "A named summon stays yours: only an adopted creature can be given."));
        }
        if (found.diedAt() != null) {
            return refused(
                    "Individual.Dead",
                    Text.key("helixcore.refusal.creature_dead_stays", "It died, so it cannot be given."));
        }
        Result<Individual> wearing = creatureWearsGear(found, to);
        if (wearing != null) {
            return wearing;
        }
        boolean there = to.player() != null
                ? to.player().value().equals(found.owner())
                : to.groupId() != null ? to.groupId().equals(found.group()) : found.unowned();
        return there
                ? refused(
                        "Individual.AlreadyTheirs",
                        Text.key("helixcore.refusal.creature_already_theirs", "It is already theirs."))
                : null;
    }

    private Result<Individual> full(IndividualsApi.Recipient to) {
        if (to.player() != null) {
            synchronized (this) {
                return taken(to.player()) < perPlayer.getAsInt()
                        ? null
                        : refused(
                                "Individual.Full",
                                Text.key(
                                        "helixcore.refusal.creature_theirs_full",
                                        "They cannot take another creature."));
            }
        }
        if (to.groupId() == null) {
            return null;
        }
        GroupService asked = groups;
        if (asked == null || asked.find(to.groupId()).isEmpty()) {
            return noRecord();
        }
        synchronized (this) {
            return room(to.groupId(), 1)
                    ? null
                    : refused(
                            "Individual.GroupFull",
                            Text.key(
                                    "helixcore.refusal.creature_group_full",
                                    "That group cannot take another creature."));
        }
    }

    // With the record claimed, and for a player their turn held.
    private Result<Individual> moved(Turn turn, Individual found, IndividualsApi.Recipient to) {
        Result<Individual> wearing = creatureWearsGear(found, to);
        if (wearing != null) {
            return wearing;
        }
        String group = to.groupId();
        Object place = group != null ? group : to.player();
        synchronized (this) {
            Result<Individual> refused = full(to);
            if (refused != null) {
                return refused;
            }
            reserve(place, 1);
        }
        Runnable free = once(() -> reserve(place, -1));
        try {
            Group into = group == null ? null : groups.find(group).orElse(null);
            if (group != null && into == null) {
                return refused(
                        "Individual.GroupGone",
                        Text.key("helixcore.refusal.creature_group_gone", "That group is gone."));
            }
            Individual next = group == null
                    ? found.ownedBy(to.player() == null ? null : to.player().value())
                    : found.heldBy(group, into.owner());
            if (!save(next, free)) {
                return notSaved();
            }
        } finally {
            synchronized (this) {
                free.run();
            }
        }
        Individual now;
        synchronized (this) {
            offers.values().removeIf(offer -> offer.record().equals(found.id()));
            now = records.get(found.id());
        }
        turn.news = new IndividualsApi.Change(IndividualsApi.Change.Kind.CHANGED, now);
        return Result.success(now);
    }

    // Run with the monitor held; only the first run counts.
    private static Runnable once(Runnable giveBack) {
        boolean[] done = {false};
        return () -> {
            if (!done[0]) {
                done[0] = true;
                giveBack.run();
            }
        };
    }

    // With the monitor held. Nobody's creature takes no place.
    private void reserve(Object place, int by) {
        if (place != null) {
            coming.merge(place, by, Integer::sum);
        }
    }

    // With the monitor held: the living, the unreadable and those on their way, which is what a limit counts.
    private int taken(PlayerId owner) {
        return alive(of(owner)) + lost(owner, null) + coming.getOrDefault(owner, 0);
    }

    // A change to a record that is no player's: there is no turn to hold.
    private <T> Result<T> unturned(Function<Turn, Result<T>> change) {
        Turn turn = new Turn();
        Result<T> done = change.apply(turn);
        if (turn.news != null) {
            tell(turn.news);
        }
        return done;
    }

    private static <T> Result<T> refused(String code, Text text) {
        return Result.failure(Error.conflict(code, text));
    }

    private static <T> Result<T> noOffer() {
        return refused(
                "Individual.NoOffer", Text.key("helixcore.refusal.creature_no_offer", "There is no offer to accept."));
    }

    private void tellLeader(PlayerId by, Individual gone) {
        GroupService asked = groups;
        if (gone.group() == null || asked == null) {
            return;
        }
        asked.find(gone.group())
                .map(group -> PlayerId.of(group.owner()))
                .filter(leader -> !leader.equals(by))
                .ifPresent(leader -> news.execute(() -> released.tell(leader, by, gone)));
    }

    private <T> Result<T> claimed(UUID id, Supplier<Result<T>> change) {
        synchronized (this) {
            if (!handled.add(id)) {
                return busy();
            }
        }
        try {
            return change.get();
        } finally {
            synchronized (this) {
                handled.remove(id);
            }
        }
    }

    /** Whether this record is being changed right now; the caller holds no lock of this service. */
    public boolean recordIsBeingChanged(UUID id) {
        synchronized (this) {
            return handled.contains(id);
        }
    }

    // A townsperson has a record so that it is somebody, not so that anyone owns it.
    private static <T> Result<T> townsperson() {
        return refused(
                "Individual.Townsperson", Text.key("helixcore.refusal.creature_townsperson", "That is a townsperson."));
    }

    private boolean isTownsperson(UUID id) {
        return find(id).map(Individual::isTownsperson).orElse(false);
    }

    // A change the player asks for to one record: theirs, or their group's.
    private <T> Result<T> handling(PlayerId actor, UUID id, BiFunction<Turn, Individual, Result<T>> change) {
        if (actor == null) {
            return noRecord();
        }
        return alone(
                actor,
                turn -> claimed(id, () -> {
                    if (isTownsperson(id)) {
                        return townsperson();
                    }
                    Individual found = owned(actor, id);
                    if (found == null) {
                        return noRecord();
                    }
                    if (found.group() != null) {
                        Result<?> allowed = groups.allowed(actor, found.group(), Group.Permission.CREATURES);
                        if (!allowed.isSuccess()) {
                            return Result.failure(allowed.error());
                        }
                    }
                    return change.apply(turn, found);
                }));
    }

    // One change at a time for each player. Mods hear of it once the turn is over, so that they may act on it.
    private <T> Result<T> alone(PlayerId owner, Function<Turn, Result<T>> change) {
        Turn turn = new Turn();
        synchronized (this) {
            if (turns.putIfAbsent(Guard.notNull(owner, "player"), turn) != null) {
                return busy();
            }
        }
        Result<T> result;
        try {
            turn.state = state(owner);
            result = change.apply(turn);
        } finally {
            synchronized (this) {
                turns.remove(owner, turn);
            }
        }
        if (turn.news != null) {
            tell(turn.news);
        }
        return result;
    }

    private static <T> Result<T> busy() {
        return Result.failure(Error.conflict(
                "Summon.Busy", Text.key("helixcore.refusal.summon_busy", "Your summons are busy. Try again.")));
    }

    private synchronized void cancel(PlayerId owner) {
        Turn turn = turns.get(owner);
        if (turn != null) {
            turn.cancelled = true;
        }
    }

    // Asked on the world thread: the player may have left, or own fewer, since the call was made.
    private synchronized boolean wanted(Turn turn, PlayerId owner, Summon summon, UUID body, UUID record) {
        if (turn.cancelled) {
            return false;
        }
        if (record != null) {
            Individual now = records.get(record);
            if (now == null || !body.equals(now.body())) {
                return false;
            }
        }
        List<Summoner.Out> others = summoner.out(owner, summon.id()).stream()
                .filter(out -> !out.body().equals(body))
                .toList();
        int owned = known(turn, owner).owned().getOrDefault(summon.id(), 0) - lost(owner, summon.id());
        if (others.size() >= owned) {
            return false;
        }
        long named = of(owner).stream()
                .filter(individual -> summon.id().equals(individual.summonId()))
                .count();
        return record != null
                || others.stream().filter(out -> out.record() == null).count() < owned - named;
    }

    private boolean spawn(Turn turn, PlayerId owner, Summon summon, UUID body, UUID record, String name) {
        return summoner.spawn(
                owner,
                new Summoner.Call(summon.id(), summon.role(), body, record, name),
                () -> wanted(turn, owner, summon, body, record));
    }

    private void dismissBodies(Individual individual) {
        PlayerId owner = PlayerId.of(individual.owner());
        summoner.out(owner, individual.summonId()).stream()
                .filter(body -> individual.id().equals(body.record()))
                .forEach(body -> {
                    stances.gone(body.body());
                    summoner.dismiss(owner, body.body());
                });
    }

    private Result<Individual> renamed(Turn turn, Individual found, String name) {
        Individual next = found.named(name);
        if (Objects.equals(found, next)) {
            return Result.success(found);
        }
        if (!save(next)) {
            return notSaved();
        }
        if (next.isAdopted()) {
            wild.rename(next.body(), name);
        } else {
            summoner.rename(PlayerId.of(next.owner()), next.id(), name);
        }
        turn.news = new IndividualsApi.Change(IndividualsApi.Change.Kind.CHANGED, next);
        return Result.success(next);
    }

    // Theirs, or of a group they are in. Never under the monitor: the groups have their own lock.
    private Individual owned(PlayerId owner, UUID id) {
        Individual found = find(id).orElse(null);
        GroupService asked = groups;
        if (found == null || owner == null) {
            return null;
        }
        boolean member = found.group() != null
                && asked != null
                && asked.find(found.group())
                        .map(group -> group.ranks().containsKey(owner.value()))
                        .orElse(false);
        return member || owner.value().equals(found.owner()) ? found : null;
    }

    private void tell(IndividualsApi.Change change) {
        try {
            news.execute(() -> {
                for (Consumer<IndividualsApi.Change> listener : listeners) {
                    try {
                        listener.accept(change);
                    } catch (RuntimeException | LinkageError e) {
                        errors.accept("A mod failed while hearing about a creature", e);
                    }
                }
            });
        } catch (RuntimeException e) {
            // The change is saved; not telling the mods does not undo it.
            errors.accept("Could not tell mods about a creature", e);
        }
    }

    private static <T> Result<T> badName() {
        return Result.failure(Error.validation(
                "Individual.BadName",
                Text.key(
                        "helixcore.refusal.creature_bad_name",
                        "A name has 1 to 32 letters, digits, spaces, apostrophes, hyphens or full stops.")));
    }

    private static <T> Result<T> noRecord() {
        return Result.failure(Error.notFound(
                "Individual.Unknown", Text.key("helixcore.refusal.creature_unknown", "You have no such creature.")));
    }

    private static <T> Result<T> notSaved() {
        return Result.failure(Error.failure(
                "Individual.NotSaved",
                Text.key("helixcore.refusal.creature_not_saved", "That could not be saved, so nothing was done.")));
    }

    private static Result<Summon> notOwned(Summon summon, int owned) {
        if (owned == 0) {
            return Result.failure(Error.forbidden(
                    "Summon.NotOwned",
                    Text.key("helixcore.refusal.summon_none", "You own no {name}.")
                            .with("name", summon.name())));
        }
        return Result.failure(Error.forbidden(
                "Summon.NotOwned",
                Text.key("helixcore.refusal.summon_all_out", "All your {name} are already out.")
                        .with("name", summon.name())));
    }

    private static Result<Summon> cannotSpawn(String name) {
        return Result.failure(Error.conflict(
                "Summon.CannotSpawn",
                Text.key("helixcore.refusal.summon_cannot_spawn", "{name} could not be called here.")
                        .with("name", name)));
    }

    @Override
    public void dismiss(PlayerId player) {
        cancel(player);
        unorder(player);
        summoner.dismiss(player);
    }

    // Their summons' bodies go; an adopted creature stays, and so does its order.
    private void unorder(PlayerId player) {
        for (Stances.Ordered order : stances.ordered()) {
            if (order.owner().equals(player)
                    && recordOf(order.body()).filter(Individual::isAdopted).isEmpty()) {
                stances.gone(order.body());
            }
        }
    }

    /** Like {@link #dismiss}, and says whether any body was out. */
    public boolean sendAway(PlayerId player) {
        boolean any = summons.values().stream()
                .anyMatch(summon -> !summoner.out(player, summon.id()).isEmpty());
        dismiss(player);
        return any;
    }

    @Override
    public Map<String, Integer> owned(PlayerId player) {
        return new TreeMap<>(state(player).owned());
    }

    /** Sends a leaving player's summons away and drops what is kept in memory for them. */
    public void forget(PlayerId player) {
        List<String> gifts = new ArrayList<>();
        // Our own state first: whatever fails afterwards, they are forgotten.
        synchronized (this) {
            online.remove(player);
            cancel(player);
            offers.remove(player);
            offers.values().removeIf(offer -> player.equals(offer.to().player()));
            for (String key : List.copyOf(carrying)) {
                if (key.startsWith(player.value() + "|") && carrying.remove(key)) {
                    gifts.add(key.substring(key.indexOf('|') + 1));
                }
            }
            states.remove(player);
            lastKills.remove(player);
        }
        unorder(player);
        guarded("send away the summons of " + player.value(), () -> summoner.dismiss(player));
        guarded("reset the summon orders of " + player.value(), () -> summoner.passive(player, false));
        gifts.forEach(id -> guarded(
                "take back what a summon gave " + player.value(), () -> powers.set(player, PARTNER + id, List.of())));
    }

    private void guarded(String what, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            errors.accept("Could not " + what, e);
        }
    }

    private Object visit(PlayerId player) {
        return online.get(player);
    }

    // Read outside the monitor. What is read after the player left is used, but not kept.
    private Summon.State state(PlayerId player) {
        Summon.State known = states.get(Guard.notNull(player, "player"));
        if (known != null) {
            return known;
        }
        Object departed = visit(player);
        Summon.State loaded = store.load(player);
        synchronized (this) {
            if (visit(player) != departed || !online.containsKey(player)) {
                return loaded;
            }
            Summon.State first = states.putIfAbsent(player, loaded);
            return first == null ? loaded : first;
        }
    }

    private Summon.State known(Turn turn, PlayerId player) {
        return states.getOrDefault(player, turn.state);
    }

    private static Result<Summon> unknown(String summonId) {
        return Result.failure(Error.notFound(
                "Summon.Unknown",
                Text.key("helixcore.refusal.summon_unknown", "There is no summon {id}.")
                        .with("id", String.valueOf(summonId))));
    }

    private void bind(String summonId) {
        Summon used = summons.get(summonId);
        if (used != null) {
            summoner.bind(used.id(), used.bond().leash(), used.bond().sharedDamage());
        }
    }
}
