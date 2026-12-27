package net.ofatech.helixcore.application.rival;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.RivalsApi;
import net.ofatech.helixcore.application.BackgroundWriter;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.creature.EncounterService;
import net.ofatech.helixcore.application.summon.Adoptable;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.rival.Killer;
import net.ofatech.helixcore.domain.model.rival.Owed;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.Rival.State;
import net.ofatech.helixcore.domain.model.rival.RivalChoice;
import net.ofatech.helixcore.domain.model.rival.RivalKind;
import net.ofatech.helixcore.domain.ports.RivalFacts;
import net.ofatech.helixcore.domain.ports.RivalStore;
import net.ofatech.helixcore.domain.ports.RivalWorld;
import net.ofatech.helixcore.domain.ports.StateStore;

/** The rivals there are, and what happens to them. */
public final class RivalService implements RivalsApi {

    /** Players below this level are too new to be hunted. */
    private static final int LEAST_LEVEL = 5;

    private static final int MOST_PER_PLAYER = 3;
    private static final int MOST_OUT = 10;
    private static final double RETURN_CHANCE = 0.1;
    private static final Duration LOOK_EVERY = Duration.ofMinutes(1);
    private static final Duration REST = Duration.ofHours(20);
    private static final Duration WARNING = Duration.ofSeconds(60);

    /** How long it stays without its player hitting it or being hit. */
    private static final Duration PATIENCE = Duration.ofMinutes(4);

    private static final Duration FORGETS_AFTER = Duration.ofDays(30);

    /** One stay of a rival in the world. */
    private static final class Visit {
        final UUID rival;
        final PlayerId player;
        final RivalKind kind;
        final Set<PlayerId> attackers = ConcurrentHashMap.newKeySet();
        final Set<PlayerId> healers = ConcurrentHashMap.newKeySet();
        final Map<String, Double> wounds = new HashMap<>();
        Instant lastFight;

        Visit(UUID rival, PlayerId player, RivalKind kind, Instant now) {
            this.rival = rival;
            this.player = player;
            this.kind = kind;
            lastFight = now;
        }
    }

    private final Entries<RivalKind> kinds;
    // Writes off the callers' threads: world threads wait for this service's lock, so it never waits for the disk.
    private final BackgroundWriter<Snapshot> writer;
    private final StateStore<RivalChoice> choices;
    private final RivalFacts facts;
    private final BiPredicate<PlayerId, Prize> reward;
    private final BooleanSupplier on;
    private final BiConsumer<PlayerId, Text> notices;
    private final BiConsumer<String, Throwable> errors;
    private final RandomGenerator random;
    private final Clock clock;
    private final Map<UUID, Rival> rivals = new ConcurrentHashMap<>();

    /** Rewards still to be paid, and those taken out of the save that are being paid; both under the monitor. */
    private final List<Owed> owed = new ArrayList<>();

    private final Map<Owed, Object> paying = new HashMap<>();
    private boolean stopped;

    private record Snapshot(List<Rival> rivals, List<Owed> owed) {}

    /** By the entity id of the body. */
    private final Map<UUID, Visit> visits = new ConcurrentHashMap<>();

    // Bodies that are becoming or became a rival. One stays in the world only until its removal runs, so the
    // oldest are dropped: a server that runs for weeks would keep every one.
    private final Set<UUID> becoming = Collections.newSetFromMap(new LinkedHashMap<UUID, Boolean>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
            return size() > TAKEN_REMEMBERED;
        }
    });

    static final int TAKEN_REMEMBERED = 1000;

    /** Lower case roles that never become rivals, by who excluded them. */
    private final Map<Object, String> excluded = new ConcurrentHashMap<>();

    /** Registered roles nobody looked at yet, spelled as registered: the game's own lookup needs that. */
    private final Set<String> unchecked = new HashSet<>();

    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private Predicate<String> risky;
    private final List<Consumer<Change>> listeners = new CopyOnWriteArrayList<>();
    private volatile Executor announcer = Runnable::run;
    private volatile RivalWorld world;
    private Instant nextLook = Instant.MIN;

    /** What a player is paid for a rival beaten for good, and what to tell them if they cannot be. */
    public record Prize(List<Action> actions, Text tooSoon) {}

    /**
     * No visit outlives the server: a rival that was coming or out is away again.
     *
     * @param choices what each player chose about rivals
     * @param reward pays one player for a rival beaten for good, unless they were paid for one too recently;
     *     {@code false} only when nothing was given because they are gone, so they are still owed
     * @param on whether an admin switched rivals on
     * @param notices tells a player something about one of their rivals
     * @param errors receives what went wrong
     */
    public RivalService(
            Tables tables,
            RivalStore store,
            StateStore<RivalChoice> choices,
            RivalFacts facts,
            BiPredicate<PlayerId, Prize> reward,
            BooleanSupplier on,
            BiConsumer<PlayerId, Text> notices,
            BiConsumer<String, Throwable> errors,
            RandomGenerator random,
            Clock clock) {
        kinds = new Entries<>(tables, "rivals", "Rivals");
        this.choices = choices;
        this.facts = facts;
        this.reward = reward;
        this.on = on;
        this.notices = notices;
        this.errors = errors;
        this.random = random;
        this.clock = clock;
        Collection<Rival> saved = store.load();
        for (Rival rival : saved) {
            if (!(rival.state() instanceof State.Ended)) {
                rivals.put(rival.id(), rival.left(clock.instant()));
            }
        }
        writer = new BackgroundWriter<>(
                "rivals",
                state -> store.save(state.rivals(), state.owed()),
                () -> true,
                state -> Set.of(),
                new Snapshot(List.of(), List.of()));
        writer.announce(Runnable::run, errors);
        owed.addAll(store.owed());
        if (!List.copyOf(rivals.values()).containsAll(saved)) {
            save();
        }
    }

    /**
     * Until this is called, a save writes at once.
     *
     * @param thread one thread that writes
     * @param retry how long after a failed write it is tried again
     * @param then where what waited for a write runs, such as paying for a rival that ended
     */
    public void writeOn(Executor thread, Duration retry, Executor then) {
        writer.on(thread, retry);
        writer.announce(then, errors);
    }

    /**
     * Pays through the encounter rewards. A refusal for the 20-hour wait is told, so it counts as done.
     */
    public static BiPredicate<PlayerId, Prize> paidBy(EncounterService encounters, BiConsumer<PlayerId, Text> notices) {
        return (player, prize) -> {
            boolean[] tooSoon = {false};
            return encounters.payOne(
                            player,
                            new EncounterReward("rival:defeated", prize.actions(), EncounterReward.DEFAULT_COOLDOWN),
                            "rival:defeated",
                            () -> {
                                tooSoon[0] = true;
                                notices.accept(player, prize.tooSoon());
                            })
                    || tooSoon[0];
        };
    }

    /** @return whether everything was written within the limit */
    public boolean flush(Duration limit) {
        // The worlds are gone by now: what was about to be paid is owed again, and nothing more is taken.
        synchronized (this) {
            stopped = true;
            if (!paying.isEmpty()) {
                owed.addAll(paying.keySet());
                paying.clear();
                save();
            }
        }
        return writer.flush(limit);
    }

    // With the monitor held. False while the disk refuses, so what depends on a save does not happen.
    private boolean save() {
        writer.save(new Snapshot(all(), List.copyOf(owed)));
        return writer.healthy();
    }

    // Asked for after this thread's locks are released, as its answer may be given at once.
    private void whenWritten(Consumer<Boolean> then) {
        Later.run(() -> writer.whenWritten(then));
    }

    private void onceSaved(Runnable then) {
        Later.run(() -> {
            if (writer.written()) {
                then.run();
            } else {
                writer.after(then);
            }
        });
    }

    @Override
    public Subscription register(String modId, int priority, String role, RivalKind kind) {
        if (Adoptable.leaves(role)) {
            errors.accept(
                    "The rival kind " + role + " of " + modId + " is refused: it wanders off by itself, so the game"
                            + " would take it away.",
                    null);
            return () -> {};
        }
        Subscription registered = kinds.put(modId, priority, role, Guard.notNull(kind, "kind"));
        synchronized (this) {
            unchecked.add(role);
        }
        check();
        return registered;
    }

    /**
     * A creature killed a player. A rival that did is never made a second one, and wins only against its own player.
     *
     * @return the rival it became, answered once that is on disk; only then may the creature be taken out of the world
     */
    public CompletableFuture<Optional<Rival>> killed(PlayerId player, Killer killer) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Visit visit = visits.get(killer.body());
                if (visit != null) {
                    if (visit.player.equals(player)) {
                        Rival before = rivals.get(visit.rival);
                        Rival won = before.won(clock.instant());
                        settle(won, before);
                        tellPlayer(
                                player,
                                Text.key("helixcore.rival.beat_again", "{name} beat you again and grows stronger.")
                                        .with("name", title(won)));
                        tell(won, What.WON);
                    }
                    return nothing();
                }
            }
            return become(player, killer, true);
        }
    }

    private static CompletableFuture<Optional<Rival>> nothing() {
        return CompletableFuture.completedFuture(Optional.empty());
    }

    private CompletableFuture<Optional<Rival>> become(PlayerId player, Killer killer, boolean roll) {
        // Asked before the lock: these take other services' locks.
        if (facts.member(killer.body())
                || !facts.online(player)
                || facts.level(player) < LEAST_LEVEL
                || facts.dueling(player)) {
            return nothing();
        }
        synchronized (this) {
            return made(player, killer, roll);
        }
    }

    private CompletableFuture<Optional<Rival>> made(PlayerId player, Killer killer, boolean roll) {
        RivalKind kind = kind(killer.role());
        List<Rival> theirs = of(player);
        if (kind == null
                || !on.getAsBoolean()
                || !killer.free()
                || visits.containsKey(killer.body())
                || becoming.contains(killer.body())
                || choices.load(player).refused()
                || theirs.size() >= MOST_PER_PLAYER
                || (roll && random.nextDouble() >= kind.chance())) {
            return nothing();
        }
        Rival met = Rival.made(
                UUID.randomUUID(), player, killer.role(), name(kind, theirs), killer.level(), clock.instant());
        Rival made = roll ? met : met.sentAfter();
        rivals.put(made.id(), made);
        becoming.add(killer.body());
        save();
        CompletableFuture<Optional<Rival>> answer = new CompletableFuture<>();
        Text line = (roll
                        ? Text.key("helixcore.rival.killed_you", "{name} killed you and will remember it.")
                        : Text.key("helixcore.rival.after_you", "{name} is after you now."))
                .with("name", made.name());
        whenWritten(written -> answer.complete(kept(made.id(), player, killer.body(), line, written)));
        return answer;
    }

    // What may have changed while it was written is asked again.
    private Optional<Rival> kept(UUID id, PlayerId player, UUID body, Text line, boolean written) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                // A body that did become a rival stays listed: it is in the world until its removal runs there.
                Rival rival = rivals.get(id);
                if (rival == null) {
                    becoming.remove(body);
                    return Optional.empty();
                }
                boolean wanted = on.getAsBoolean() && !choices.load(player).refused();
                if (!written || !wanted) {
                    becoming.remove(body);
                    rivals.remove(id);
                    // The newest state asked for must not hold it.
                    save();
                    if (!written) {
                        tellPlayer(
                                player,
                                Text.key("helixcore.rival.not_saved", "A rival could not be saved, so none was made."));
                    }
                    return Optional.empty();
                }
                tellPlayer(player, line);
                tell(rival, What.MADE);
                return Optional.of(rival);
            }
        }
    }

    /** A name none of the player's other rivals has, while there is one. */
    private String name(RivalKind kind, List<Rival> theirs) {
        List<String> free = new ArrayList<>(kind.names());
        theirs.forEach(rival -> free.remove(rival.name()));
        List<String> names = free.isEmpty() ? kind.names() : free;
        return names.get(random.nextInt(names.size()));
    }

    @Override
    public List<Rival> all() {
        return new ArrayList<>(rivals.values());
    }

    @Override
    public List<Rival> of(PlayerId player) {
        return rivals.values().stream()
                .filter(rival -> rival.player().equals(player))
                .toList();
    }

    /** What becomes of a blow a rival takes. */
    public enum Blow {
        /** It hurts like any other. */
        LANDS,
        /** It does nothing: the rival is leaving. */
        TURNED,
        /** It kills the rival for good. */
        LAST
    }

    /** How a rival treats someone. */
    public enum Stance {
        HUNTS,
        IGNORES,
        /** As its kind does. */
        USUAL
    }

    /** Whether this body is a rival's, or a creature turning into one. */
    public synchronized boolean isBody(UUID body) {
        return visits.containsKey(body) || becoming.contains(body);
    }

    /**
     * @param world the world rivals visit
     */
    public void world(RivalWorld world) {
        this.world = Guard.notNull(world, "world");
    }

    /**
     * Lets rivals come and go; called every second.
     *
     * @param onWorld runs work for a player on the thread of their world, or not at all if they are in none
     */
    public void tick(BiConsumer<PlayerId, Runnable> onWorld) {
        List<Rival> arriving = new ArrayList<>();
        List<Rival> out = new ArrayList<>();
        Set<PlayerId> hunted = new HashSet<>();
        synchronized (this) {
            Instant now = clock.instant();
            boolean hunting = on.getAsBoolean();
            boolean look = hunting && !now.isBefore(nextLook);
            if (look) {
                nextLook = now.plus(LOOK_EVERY);
            }
            for (Rival rival : all()) {
                switch (rival.state()) {
                    case State.Coming coming -> {
                        if (!hunting || !facts.online(rival.player())) {
                            sendAway(rival);
                        } else if (!now.isBefore(coming.arrives())) {
                            arriving.add(rival);
                        }
                    }
                    case State.Out there -> {
                        Visit visit = visits.get(there.body());
                        if (!hunting || visit == null || !now.isBefore(visit.lastFight.plus(PATIENCE))) {
                            sendAway(rival);
                        } else {
                            out.add(rival);
                        }
                    }
                    case State.Away away -> {
                        if (look && facts.online(rival.player())) {
                            hunted.add(rival.player());
                        }
                    }
                    case State.Ended ended -> {}
                }
            }
        }
        arriving.forEach(rival -> onWorld.accept(rival.player(), () -> arrive(rival.id(), onWorld)));
        hunted.forEach(player -> onWorld.accept(player, () -> look(player)));
        out.forEach(rival -> onWorld.accept(rival.player(), () -> turnedBack(rival.id(), rival.player())));
        payOwed(onWorld);
    }

    // The land is asked about with no lock held: that waits for the player's world.
    private void turnedBack(UUID id, PlayerId player) {
        if (!world.sheltered(player)) {
            return;
        }
        try (var _ = Later.hold()) {
            synchronized (this) {
                Rival rival = rivals.get(id);
                if (rival != null && rival.state() instanceof State.Out) {
                    sendAway(rival);
                }
            }
        }
    }

    // Each reward leaves the save first and is paid only once that is on disk, so it is never paid twice.
    private void payOwed(BiConsumer<PlayerId, Runnable> onWorld) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                List<Owed> due = stopped
                        ? List.of()
                        : owed.stream()
                                .filter(debt -> facts.online(debt.player()) && kinds.get(debt.role()) != null)
                                .toList();
                if (due.isEmpty()) {
                    return;
                }
                owed.removeAll(due);
                Map<Owed, Object> claims = new HashMap<>();
                due.forEach(debt -> claims.put(debt, new Object()));
                paying.putAll(claims);
                save();
                claims.forEach((debt, claim) -> whenWritten(written -> {
                    if (written) {
                        onWorld.accept(debt.player(), () -> pay(debt, claim));
                    } else {
                        putBack(debt, claim);
                    }
                }));
            }
        }
    }

    private synchronized void putBack(Owed debt, Object claim) {
        if (paying.remove(debt, claim)) {
            owed.add(debt);
            save();
        }
    }

    // Asked before the lock is taken: some answers come from the player's world, which may be waiting for the lock.
    private boolean goodMoment(PlayerId player) {
        return on.getAsBoolean()
                && facts.online(player)
                && !facts.dueling(player)
                && !facts.fighting(player)
                && !choices.load(player).refused()
                && world.reachable(player)
                && !world.sheltered(player)
                && !facts.nearHome(player);
    }

    private void look(PlayerId player) {
        boolean good = goodMoment(player);
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!on.getAsBoolean() || choices.load(player).refused()) {
                    return;
                }
                Instant now = clock.instant();
                for (Rival rival : of(player)) {
                    if (rival.state() instanceof State.Away
                            && !now.isBefore(rival.lastSeen().plus(FORGETS_AFTER))
                            && end(rival.id())) {
                        tellPlayer(
                                player,
                                Text.key("helixcore.rival.gave_up", "{name} gave up hunting you.")
                                        .with("name", title(rival)));
                    }
                }
                if (!good || !room(player)) {
                    return;
                }
                for (Rival rival : of(player)) {
                    if (kind(rival.role()) != null
                            && !now.isBefore(rival.lastSeen().plus(REST))
                            && random.nextDouble() < RETURN_CHANCE) {
                        warn(rival);
                        return;
                    }
                }
            }
        }
    }

    private boolean room(PlayerId player) {
        return rivals.values().stream().filter(RivalService::active).count() < MOST_OUT
                && of(player).stream().noneMatch(RivalService::active);
    }

    private void warn(Rival rival) {
        Rival coming = rival.coming(clock.instant().plus(WARNING));
        rivals.put(rival.id(), coming);
        tellPlayer(
                rival.player(),
                Text.key("helixcore.rival.found_trail", "{name} has found your trail.")
                        .with("name", title(rival)));
        tell(coming, What.COMING);
    }

    private static boolean active(Rival rival) {
        return rival.state() instanceof State.Coming || rival.state() instanceof State.Out;
    }

    // Saved before the body exists, so a restart can never leave a body nobody knows.
    private void arrive(UUID id, BiConsumer<PlayerId, Runnable> onWorld) {
        Rival warned = rivals.get(id);
        boolean good = warned != null && goodMoment(warned.player());
        int level = warned == null ? 0 : facts.level(warned.player());
        UUID body = UUID.randomUUID();
        try (var _ = Later.hold()) {
            synchronized (this) {
                Rival rival = rivals.get(id);
                Instant now = clock.instant();
                if (rival == null
                        || !(rival.state() instanceof State.Coming coming)
                        || now.isBefore(coming.arrives())) {
                    return;
                }
                RivalKind kind = kind(rival.role());
                if (!good || kind == null) {
                    lost(rival, now);
                    save();
                    return;
                }
                rivals.put(id, rival.out(body, level, now));
                Visit visit = new Visit(id, rival.player(), kind, now);
                visits.put(body, visit);
                save();
                whenWritten(written -> {
                    if (written) {
                        onWorld.accept(rival.player(), () -> appear(body, visit, rival));
                    } else {
                        stayedAway(body, visit, rival);
                    }
                });
            }
        }
    }

    // The body appears with no lock held: that waits for the player's world, whose thread takes this lock.
    private void appear(UUID body, Visit visit, Rival before) {
        if (!goodMoment(before.player())) {
            stayedAway(body, visit, before);
            return;
        }
        Rival out;
        synchronized (this) {
            if (visits.get(body) != visit) {
                return;
            }
            out = rivals.get(visit.rival);
        }
        boolean appeared = appears(out, visit.kind, body);
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (visits.get(body) != visit) {
                    // Sent away or ended meanwhile, maybe before there was a body to take out.
                    world.remove(body);
                } else if (appeared) {
                    tell(rivals.get(visit.rival), What.ARRIVED);
                } else {
                    world.remove(body);
                    stayedAway(body, visit, before);
                }
            }
        }
    }

    private void stayedAway(UUID body, Visit visit, Rival before) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (visits.get(body) != visit) {
                    return;
                }
                visits.remove(body);
                lost(before, clock.instant());
                save();
            }
        }
    }

    private void lost(Rival rival, Instant now) {
        rivals.put(rival.id(), rival.left(now));
        tellPlayer(
                rival.player(),
                Text.key("helixcore.rival.lost_trail", "{name} lost your trail.")
                        .with("name", title(rival)));
    }

    private boolean appears(Rival rival, RivalKind kind, UUID body) {
        try {
            return world.appear(rival, body, kind.fullName(rival), kind.look(rival));
        } catch (RuntimeException | LinkageError e) {
            errors.accept("Could not bring the rival " + rival.name() + " into the world", e);
            return false;
        }
    }

    @Override
    public String title(Rival rival) {
        RivalKind kind = kinds.get(rival.role());
        return kind == null ? rival.name() : kind.fullName(rival);
    }

    /** It goes away with nothing decided. */
    private void sendAway(Rival rival) {
        settle(rival.left(clock.instant()), rival);
    }

    /** Ends a visit, or the warning before one. */
    private void settle(Rival next, Rival before) {
        rivals.put(next.id(), next);
        if (before.state() instanceof State.Out out) {
            save();
            leave(out.body());
        }
    }

    // Called under the lock: removing only queues work for the body's world and runs no code of another mod.
    private void leave(UUID body) {
        visits.remove(body);
        world.remove(body);
    }

    /**
     * A rival's body is about to be hurt.
     *
     * @param by the player who hurts it, if one does
     * @param cause the game's id of the kind of damage
     * @param deadly whether it would die of it
     * @return what must become of the blow
     */
    public Blow hurt(UUID body, Optional<PlayerId> by, String cause, double amount, boolean deadly) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Visit visit = visits.get(body);
                if (visit == null) {
                    return Blow.TURNED;
                }
                Instant now = clock.instant();
                Rival rival = rivals.get(visit.rival);
                by.ifPresent(visit.attackers::add);
                if (by.filter(visit.player::equals).isPresent()) {
                    visit.lastFight = now;
                    rival = rival.fought();
                    rivals.put(rival.id(), rival);
                }
                visit.wounds.merge(cause, amount, Double::sum);
                if (!deadly) {
                    return Blow.LANDS;
                }
                Rival next = rival.struckDown(visit.kind.escapes(), visit.wounds, now);
                if (next.state() instanceof State.Ended) {
                    return defeated(rival, visit, body);
                }
                settle(next, rival);
                boolean escaped = next.escapes() > rival.escapes();
                Text gone = escaped
                        ? Text.key("helixcore.rival.got_away", "{name} got away and will remember this.")
                        : Text.key("helixcore.rival.went_away", "{name} went away.");
                tellPlayer(visit.player, gone.with("name", title(next)));
                if (escaped) {
                    tell(next, What.ESCAPED);
                }
                return Blow.TURNED;
            }
        }
    }

    // The end and who is owed for it are saved in one write; see payOwed for the paying.
    private Blow defeated(Rival rival, Visit visit, UUID body) {
        Set<PlayerId> fought = new HashSet<>(visit.attackers);
        fought.addAll(visit.healers);
        String name = title(rival);
        if (!end(
                rival,
                false,
                fought.stream()
                        .map(player -> new Owed(rival.id(), player, rival.role(), name))
                        .toList())) {
            Later.run(() -> errors.accept(
                    "The rival " + rival.name() + " goes away instead of ending, and nobody is paid",
                    new IllegalStateException("Its end could not be saved")));
            tellPlayer(
                    visit.player,
                    Text.key("helixcore.rival.went_away", "{name} went away.").with("name", name));
            return Blow.TURNED;
        }
        visits.remove(body);
        tellPlayer(
                visit.player,
                Text.key("helixcore.rival.dead", "{name} is dead for good.").with("name", name));
        return Blow.LAST;
    }

    // On the player's world thread. The reward is out of the save by now, so it is owed again only when surely
    // nothing was given; what throws is not tried again.
    private void pay(Owed debt, Object claim) {
        synchronized (this) {
            if (!paying.remove(debt, claim)) {
                return;
            }
        }
        String who = debt.player() + " for the rival " + debt.name();
        RivalKind kind = kinds.get(debt.role());
        if (kind == null) {
            oweAgain(debt);
            return;
        }
        try {
            if (!reward.test(debt.player(), new Prize(kind.actions(), tooSoon(debt)))) {
                oweAgain(debt);
            }
        } catch (RuntimeException | LinkageError e) {
            errors.accept("Could not pay " + who, e);
        }
    }

    private void oweAgain(Owed debt) {
        synchronized (this) {
            if (!owes(debt)) {
                owed.add(debt);
                save();
                return;
            }
        }
        notices.accept(debt.player(), alreadyOwed(debt));
    }

    private static Text alreadyOwed(Owed debt) {
        return Text.key(
                        "helixcore.rival.already_owed",
                        "You are already owed a reward for this kind of rival, so you get none for {name}.")
                .with("name", debt.name());
    }

    private static Text tooSoon(Owed debt) {
        return Text.key(
                        "helixcore.rival.too_soon",
                        "{name} is dead for good. You had a rival reward less than 20 hours ago, so you get none for this one.")
                .with("name", debt.name());
    }

    // One reward for each player and kind is enough, as the wait between rewards allows no second one.
    private boolean owes(Owed debt) {
        return Stream.concat(owed.stream(), paying.keySet().stream())
                .anyMatch(other ->
                        other.player().equals(debt.player()) && other.role().equalsIgnoreCase(debt.role()));
    }

    /** A rival's body hurt a player. */
    public synchronized void struck(UUID body, PlayerId player) {
        Visit visit = visits.get(body);
        if (visit != null && visit.player.equals(player)) {
            visit.lastFight = clock.instant();
        }
    }

    public synchronized void healed(PlayerId healer, PlayerId healed) {
        for (Visit visit : visits.values()) {
            if (visit.player.equals(healed) || visit.attackers.contains(healed)) {
                visit.healers.add(healer);
            }
        }
    }

    /** A body was taken out of the world by something else. */
    public synchronized void removed(UUID body) {
        Visit visit = visits.get(body);
        if (visit != null) {
            sendAway(rivals.get(visit.rival));
        }
    }

    /** A player left the server or their world, so whatever hunts them loses them. */
    public synchronized void left(PlayerId player) {
        of(player).stream().filter(RivalService::active).forEach(this::sendAway);
        // Also on entering a world: what was on its way there is asked for again.
        List<Owed> waiting = paying.keySet().stream()
                .filter(debt -> debt.player().equals(player))
                .toList();
        if (!waiting.isEmpty()) {
            paying.keySet().removeAll(waiting);
            owed.addAll(waiting);
            save();
        }
    }

    @Override
    public void refuse(PlayerId player, boolean refused) {
        choices.save(player, new RivalChoice(refused));
        if (refused) {
            left(player);
        }
    }

    @Override
    public Subscription exclude(String role) {
        Object handle = new Object();
        excluded.put(handle, Guard.notBlank(role, "role").toLowerCase(Locale.ROOT));
        return () -> excluded.remove(handle);
    }

    @Override
    public CompletableFuture<Boolean> make(PlayerId creature, PlayerId player) {
        Guard.notNull(player, "player");
        return world.take(creature.value(), killer -> {
            try (var _ = Later.hold()) {
                return become(player, killer, false).thenApply(Optional::isPresent);
            }
        });
    }

    @Override
    public boolean send(UUID id) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Rival rival = rivals.get(id);
                if (rival == null
                        || !(rival.state() instanceof State.Away)
                        || !on.getAsBoolean()
                        || !facts.online(rival.player())
                        || choices.load(rival.player()).refused()
                        || kind(rival.role()) == null
                        || !room(rival.player())) {
                    return false;
                }
                warn(rival);
                return true;
            }
        }
    }

    @Override
    public void forget(PlayerId player) {
        of(player).forEach(rival -> end(rival.id()));
    }

    /** A player that creatures are told to forget loses their rivals too, whoever asked. */
    public void follow(net.ofatech.helixcore.application.creature.CreatureMemoryService memories) {
        memories.onForget((player, at) -> {
            forget(PlayerId.of(player));
            if (!of(PlayerId.of(player)).isEmpty()) {
                throw new IllegalStateException("Not every rival of " + player + " could be ended");
            }
        });
    }

    @Override
    public boolean refused(PlayerId player) {
        return choices.load(player).refused();
    }

    @Override
    public void onChange(Consumer<Change> listener) {
        listeners.add(Guard.notNull(listener, "listener"));
    }

    /**
     * Sets how listeners are told of changes; until this is called they are told on the thread that made the change.
     *
     * @param executor runs one task at a time, in order
     */
    public void announce(Executor executor) {
        announcer = Guard.notNull(executor, "executor");
    }

    private void tellPlayer(PlayerId player, Text line) {
        Later.run(() -> notices.accept(player, line));
    }

    private void tell(Rival rival, What what) {
        Later.run(() -> announce(new Change(rival, what)));
    }

    private void announce(Change change) {
        for (Consumer<Change> listener : listeners) {
            try {
                announcer.execute(() -> {
                    try {
                        listener.accept(change);
                    } catch (RuntimeException | LinkageError e) {
                        errors.accept("A listener to what happens to rivals failed", e);
                    }
                });
            } catch (RejectedExecutionException e) {
                // The server is stopping: nobody is left to tell.
            }
        }
    }

    /**
     * Warns once about each role that should not become rivals, now and as more are registered.
     *
     * @param looksRisky whether a role looks like a boss or a pet
     */
    public void warnAbout(Predicate<String> looksRisky) {
        synchronized (this) {
            risky = Guard.notNull(looksRisky, "looksRisky");
        }
        check();
    }

    private void check() {
        List<String> roles;
        Predicate<String> looks;
        synchronized (this) {
            if (risky == null) {
                return;
            }
            looks = risky;
            roles = List.copyOf(unchecked);
            unchecked.clear();
        }
        for (String role : roles) {
            if (!excluded(role) && looks.test(role) && warned.add(role.toLowerCase(Locale.ROOT))) {
                errors.accept(
                        role
                                + " looks like a boss or a tamed animal, but may become a rival: after it kills a player it"
                                + " is taken out of the world. Add it to neverRivals in a data pack if that is wrong.",
                        null);
            }
        }
    }

    private boolean excluded(String role) {
        return excluded.containsValue(role.toLowerCase(Locale.ROOT));
    }

    /** How a role becomes a rival; null if it does not. */
    private RivalKind kind(String role) {
        return excluded(role) ? null : kinds.get(role);
    }

    // One whose end cannot be saved only goes away.
    @Override
    public boolean end(UUID rival) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Rival known = rivals.get(rival);
                return known != null && end(known, true, List.of());
            }
        }
    }

    /**
     * @param remove whether its body is taken out of the world, not left to die there
     */
    private boolean end(Rival rival, boolean remove, List<Owed> rewards) {
        rivals.remove(rival.id());
        List<Owed> dropped = rewards.stream().filter(this::owes).toList();
        rewards = rewards.stream().filter(debt -> !owes(debt)).toList();
        owed.addAll(rewards);
        if (!save()) {
            owed.removeAll(rewards);
            rivals.put(rival.id(), rival);
            sendAway(rival);
            save();
            return false;
        }
        if (remove && rival.state() instanceof State.Out out) {
            leave(out.body());
        }
        Change ended = new Change(rival.end(), What.ENDED);
        onceSaved(() -> announce(ended));
        dropped.forEach(debt -> onceSaved(() -> notices.accept(debt.player(), alreadyOwed(debt))));
        return true;
    }

    /**
     * @return the level of a rival's body; empty for any other creature
     */
    public OptionalInt level(UUID body) {
        Visit visit = visits.get(body);
        Rival rival = visit == null ? null : rivals.get(visit.rival);
        return rival == null ? OptionalInt.empty() : OptionalInt.of(rival.level());
    }

    /**
     * @return how the creature with this entity id treats a player
     */
    public Stance stance(UUID body, PlayerId player) {
        Visit visit = visits.get(body);
        if (visit == null) {
            return Stance.USUAL;
        }
        if (visit.player.equals(player)) {
            return Stance.HUNTS;
        }
        return visit.attackers.contains(player) ? Stance.USUAL : Stance.IGNORES;
    }

    /**
     * @param body the entity id of a body that carries the rival's id
     * @return whether that body is the rival's own; any other is a leftover and must go
     */
    public boolean belongs(UUID rival, UUID body) {
        Rival known = rivals.get(rival);
        return known != null
                && known.state() instanceof State.Out out
                && out.body().equals(body);
    }
}
