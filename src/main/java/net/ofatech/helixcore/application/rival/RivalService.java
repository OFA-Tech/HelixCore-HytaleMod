package net.ofatech.helixcore.application.rival;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.random.RandomGenerator;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.rival.Killer;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.Rival.State;
import net.ofatech.helixcore.domain.model.rival.RivalChoice;
import net.ofatech.helixcore.domain.model.rival.RivalKind;
import net.ofatech.helixcore.domain.ports.RivalFacts;
import net.ofatech.helixcore.domain.ports.RivalStore;
import net.ofatech.helixcore.domain.ports.RivalWorld;
import net.ofatech.helixcore.domain.ports.StateStore;

/** The rivals there are, and what happens to them. */
public final class RivalService {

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
    private final RivalStore store;
    private final StateStore<RivalChoice> choices;
    private final RivalFacts facts;
    private final BiConsumer<PlayerId, List<Action>> reward;
    private final BooleanSupplier on;
    private final BiConsumer<PlayerId, String> notices;
    private final BiConsumer<String, Throwable> errors;
    private final RandomGenerator random;
    private final Clock clock;
    private final Map<UUID, Rival> rivals = new ConcurrentHashMap<>();

    /** By the entity id of the body. */
    private final Map<UUID, Visit> visits = new ConcurrentHashMap<>();

    private volatile RivalWorld world;
    private Instant nextLook = Instant.MIN;

    /**
     * No visit outlives the server: a rival that was coming or out is away again.
     *
     * @param choices what each player chose about rivals
     * @param reward pays one player for a rival beaten for good, unless they were paid for one too recently
     * @param on whether an admin switched rivals on
     * @param notices tells a player something about one of their rivals
     * @param errors receives what went wrong
     */
    public RivalService(
            Tables tables,
            RivalStore store,
            StateStore<RivalChoice> choices,
            RivalFacts facts,
            BiConsumer<PlayerId, List<Action>> reward,
            BooleanSupplier on,
            BiConsumer<PlayerId, String> notices,
            BiConsumer<String, Throwable> errors,
            RandomGenerator random,
            Clock clock) {
        kinds = new Entries<>(tables, "rivals", "Rivals");
        this.store = store;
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
        if (!List.copyOf(rivals.values()).containsAll(saved)) {
            store.save(all());
        }
    }

    /**
     * @param role the game's NPC role that becomes rivals this way
     */
    public Subscription register(String modId, int priority, String role, RivalKind kind) {
        return kinds.put(modId, priority, role, Guard.notNull(kind, "kind"));
    }

    /**
     * A creature killed a player. A rival that did is never made a second one, and wins only against its own player.
     *
     * @return the rival it became, already saved; only then may the creature be taken out of the world
     */
    public synchronized Optional<Rival> killed(PlayerId player, Killer killer) {
        Visit visit = visits.get(killer.body());
        if (visit != null) {
            if (visit.player.equals(player)) {
                Rival before = rivals.get(visit.rival);
                Rival won = before.won(clock.instant());
                settle(won, before);
                notices.accept(player, title(won) + " beat you again and grows stronger.");
            }
            return Optional.empty();
        }
        RivalKind kind = kinds.get(killer.role());
        List<Rival> theirs = of(player);
        if (kind == null
                || !on.getAsBoolean()
                || !killer.free()
                || choices.load(player).refused()
                || facts.level(player) < LEAST_LEVEL
                || facts.dueling(player)
                || theirs.size() >= MOST_PER_PLAYER
                || random.nextDouble() >= kind.chance()) {
            return Optional.empty();
        }
        Rival made = Rival.made(
                UUID.randomUUID(), player, killer.role(), name(kind, theirs), killer.level(), clock.instant());
        rivals.put(made.id(), made);
        if (!store.save(all())) {
            rivals.remove(made.id());
            return Optional.empty();
        }
        notices.accept(player, made.name() + " killed you and will remember it.");
        return Optional.of(made);
    }

    /** A name none of the player's other rivals has, while there is one. */
    private String name(RivalKind kind, List<Rival> theirs) {
        List<String> free = new ArrayList<>(kind.names());
        theirs.forEach(rival -> free.remove(rival.name()));
        List<String> names = free.isEmpty() ? kind.names() : free;
        return names.get(random.nextInt(names.size()));
    }

    public List<Rival> all() {
        return new ArrayList<>(rivals.values());
    }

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
                    case State.Out out -> {
                        Visit visit = visits.get(out.body());
                        if (!hunting || visit == null || !now.isBefore(visit.lastFight.plus(PATIENCE))) {
                            sendAway(rival);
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
        arriving.forEach(rival -> onWorld.accept(rival.player(), () -> arrive(rival.id())));
        hunted.forEach(player -> onWorld.accept(player, () -> look(player)));
    }

    // Asked before the lock is taken: some answers come from the player's world, which may be waiting for the lock.
    private boolean goodMoment(PlayerId player) {
        return on.getAsBoolean()
                && facts.online(player)
                && !facts.dueling(player)
                && !facts.fighting(player)
                && !choices.load(player).refused()
                && world.reachable(player)
                && !facts.nearHome(player);
    }

    private void look(PlayerId player) {
        boolean good = goodMoment(player);
        synchronized (this) {
            if (!on.getAsBoolean() || choices.load(player).refused()) {
                return;
            }
            Instant now = clock.instant();
            for (Rival rival : of(player)) {
                if (rival.state() instanceof State.Away
                        && !now.isBefore(rival.lastSeen().plus(FORGETS_AFTER))
                        && end(rival.id())) {
                    notices.accept(player, title(rival) + " gave up hunting you.");
                }
            }
            if (!good
                    || rivals.values().stream().filter(RivalService::active).count() >= MOST_OUT
                    || of(player).stream().anyMatch(RivalService::active)) {
                return;
            }
            for (Rival rival : of(player)) {
                if (kinds.get(rival.role()) != null
                        && !now.isBefore(rival.lastSeen().plus(REST))
                        && random.nextDouble() < RETURN_CHANCE) {
                    rivals.put(rival.id(), rival.coming(now.plus(WARNING)));
                    notices.accept(player, title(rival) + " has found your trail.");
                    return;
                }
            }
        }
    }

    private static boolean active(Rival rival) {
        return rival.state() instanceof State.Coming || rival.state() instanceof State.Out;
    }

    private void arrive(UUID id) {
        Rival warned = rivals.get(id);
        boolean good = warned != null && goodMoment(warned.player());
        synchronized (this) {
            Rival rival = rivals.get(id);
            Instant now = clock.instant();
            if (rival == null || !(rival.state() instanceof State.Coming coming) || now.isBefore(coming.arrives())) {
                return;
            }
            RivalKind kind = kinds.get(rival.role());
            UUID body = UUID.randomUUID();
            rivals.put(id, rival.out(body, facts.level(rival.player()), now));
            // Saved before the body exists, so a restart can never leave a body nobody knows.
            if (good && kind != null && store.save(all())) {
                visits.put(body, new Visit(id, rival.player(), kind, now));
                if (appears(rivals.get(id), body)) {
                    return;
                }
                visits.remove(body);
                world.remove(body);
                rivals.put(id, rival.left(now));
                store.save(all());
            }
            rivals.put(id, rival.left(now));
            notices.accept(rival.player(), title(rival) + " lost your trail.");
        }
    }

    private boolean appears(Rival rival, UUID body) {
        try {
            return world.appear(rival, body, title(rival));
        } catch (RuntimeException | LinkageError e) {
            errors.accept("Could not bring the rival " + rival.name() + " into the world", e);
            return false;
        }
    }

    private String title(Rival rival) {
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
            store.save(all());
            leave(out.body());
        }
    }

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
    public synchronized Blow hurt(UUID body, Optional<PlayerId> by, String cause, double amount, boolean deadly) {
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
        notices.accept(
                visit.player,
                title(next) + (next.escapes() > rival.escapes() ? " got away and will remember this." : " went away."));
        return Blow.TURNED;
    }

    // The end is saved before anyone is paid, so neither a failed save nor a restart can pay twice.
    private Blow defeated(Rival rival, Visit visit, UUID body) {
        if (!end(rival, false)) {
            errors.accept(
                    "The rival " + rival.name() + " goes away instead of ending, and nobody is paid",
                    new IllegalStateException("Its end could not be saved"));
            notices.accept(visit.player, title(rival) + " went away.");
            return Blow.TURNED;
        }
        visits.remove(body);
        notices.accept(visit.player, title(rival) + " is dead for good.");
        Set<PlayerId> paid = new HashSet<>(visit.attackers);
        paid.addAll(visit.healers);
        for (PlayerId player : paid) {
            try {
                reward.accept(player, visit.kind.actions());
            } catch (RuntimeException | LinkageError e) {
                errors.accept("Could not pay " + player + " for the rival " + rival.name(), e);
            }
        }
        return Blow.LAST;
    }

    /** A rival's body hurt a player. */
    public synchronized void struck(UUID body, PlayerId player) {
        Visit visit = visits.get(body);
        if (visit != null && visit.player.equals(player)) {
            visit.lastFight = clock.instant();
        }
    }

    public void healed(PlayerId healer, PlayerId healed) {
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
    }

    /**
     * @param refused whether the player wants no rivals; those they have wait until they do
     */
    public synchronized void refuse(PlayerId player, boolean refused) {
        choices.save(player, new RivalChoice(refused));
        if (refused) {
            left(player);
        }
    }

    /**
     * Ends a rival's story, paying nobody.
     *
     * @return whether there was one and its end is saved; if it could not be saved, it only goes away
     */
    public synchronized boolean end(UUID rival) {
        Rival known = rivals.get(rival);
        return known != null && end(known, true);
    }

    /**
     * @param remove whether its body is taken out of the world, not left to die there
     */
    private boolean end(Rival rival, boolean remove) {
        rivals.remove(rival.id());
        if (!store.save(all())) {
            rivals.put(rival.id(), rival);
            sendAway(rival);
            return false;
        }
        if (remove && rival.state() instanceof State.Out out) {
            leave(out.body());
        }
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
