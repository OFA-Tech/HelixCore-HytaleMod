package net.ofatech.helixcore.application.creature;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.MemoryApi;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Learning;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Row;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Rules;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.View;
import net.ofatech.helixcore.domain.ports.ActorFacts;
import net.ofatech.helixcore.domain.ports.ForgottenStore;
import net.ofatech.helixcore.domain.ports.Nearby;

/** What the creatures in the world remember about players, and what teaches them. */
public final class CreatureMemoryService implements MemoryApi {

    private static final int TICKS_A_MINUTE = 60;
    private static final Duration GRUDGE_TOLD_EVERY = Duration.ofHours(1);
    /** Creatures of one role that turn on a player within this time share one notice. */
    private static final Duration ONE_NOTICE = Duration.ofSeconds(10);

    private record Known(String role, Rules rules, CreatureMemory memory) {}

    private record Grudge(PlayerId creature, PlayerId player) {}

    private record Notice(PlayerId player, String role) {}

    private final Clock clock;
    private final Nearby nearby;
    private final ActorFacts facts;
    private final BiConsumer<PlayerId, CreatureMemory> save;
    private final Map<PlayerId, Known> known = new ConcurrentHashMap<>();
    private final ForgottenStore store;
    private final Map<UUID, Instant> forgotten;
    /** When each player was last told of each creature's grudge. */
    private final Map<Grudge, Instant> told = new HashMap<>();
    /** When each player last got a notice for a role; guarded by told. */
    private final Map<Notice, Instant> notices = new HashMap<>();

    private final List<Consumer<CreatureMemory.Change>> listeners = new CopyOnWriteArrayList<>();
    private volatile BiConsumer<PlayerId, String> grudgeTeller = (player, role) -> {};
    private volatile Executor announcer = Runnable::run;
    private volatile BiConsumer<String, Throwable> listenerErrors = (message, cause) -> {};
    private int ticks;

    /**
     * @param nearby finds the creatures near a player or a kill
     * @param facts whether a creature is fighting
     * @param store whom creatures were told to forget
     * @param save receives a creature's memory each time it changes
     */
    public CreatureMemoryService(
            Clock clock,
            Nearby nearby,
            ActorFacts facts,
            ForgottenStore store,
            BiConsumer<PlayerId, CreatureMemory> save) {
        this.clock = clock;
        this.nearby = nearby;
        this.facts = facts;
        this.store = store;
        this.save = save;
        forgotten = new ConcurrentHashMap<>(store.load());
    }

    private final List<BiConsumer<UUID, Instant>> forgetting = new CopyOnWriteArrayList<>();

    /** Told, with the time, of a player to be forgotten, for memory kept elsewhere than here. */
    public void onForget(BiConsumer<UUID, Instant> also) {
        forgetting.add(Guard.notNull(also, "also"));
    }

    /** Whether this creature's memory is at hand. */
    public boolean knows(PlayerId creature) {
        return known.containsKey(creature);
    }

    /** A creature whose kind remembers players entered the world, with what was saved on it. */
    public void appeared(PlayerId creature, String role, Rules rules, CreatureMemory memory) {
        CreatureMemory kept = memory.forgetting(forgotten);
        known.put(creature, new Known(role, rules, kept));
        if (!kept.equals(memory)) {
            save.accept(creature, kept);
        }
    }

    public void left(PlayerId creature) {
        known.remove(creature);
    }

    /**
     * @param part the part of its full health the hit took, 0 to 1
     */
    public void hurt(PlayerId creature, PlayerId player, double part) {
        learn(creature, player, what -> what.hurtFamiliarity(), what -> -Math.max(what.hurtRegard(), part));
    }

    /** A player killed a creature: those of its kind that are near enough remember it. */
    public void killed(PlayerId player, PlayerId victim) {
        Known dead = known.get(victim);
        if (dead == null) {
            return;
        }
        Set<UUID> kin = new HashSet<>();
        known.forEach((id, other) -> {
            if (!id.equals(victim) && other.role().equals(dead.role())) {
                kin.add(id.value());
            }
        });
        for (UUID witness :
                nearby.near(victim.value(), kin, dead.rules().learning().killRadius())) {
            learn(PlayerId.of(witness), player, Learning::killFamiliarity, what -> -what.killRegard());
        }
    }

    /** Creatures get to know the players who stay near them; called every second, acts once a minute. */
    public void tick(Collection<PlayerId> players) {
        if (++ticks % TICKS_A_MINUTE != 0) {
            return;
        }
        Map<Double, Set<UUID>> calm = new HashMap<>();
        known.forEach((id, creature) -> {
            if (!facts.fighting(id)) {
                calm.computeIfAbsent(creature.rules().learning().nearRadius(), radius -> new HashSet<>())
                        .add(id.value());
            }
        });
        for (PlayerId player : players) {
            calm.forEach((radius, creatures) -> {
                for (UUID creature : nearby.near(player.value(), creatures, radius)) {
                    learn(PlayerId.of(creature), player, Learning::nearFamiliarity, what -> 0);
                }
            });
        }
    }

    /** A creature hurt a player. */
    public void attacked(PlayerId creature, PlayerId player) {
        if (view(creature, player) == View.HOSTILE) {
            tellGrudge(creature, player);
        }
    }

    /**
     * @param told hears a player, and the role of a creature that is after them because of a grudge
     */
    public void onGrudge(BiConsumer<PlayerId, String> told) {
        grudgeTeller = Guard.notNull(told, "told");
    }

    /**
     * Sets how listeners are told of changes; until this is called they are told on the thread that made the change.
     *
     * @param executor runs one task at a time, in order
     * @param errors receives what a listener threw
     */
    public void announce(Executor executor, BiConsumer<String, Throwable> errors) {
        announcer = Guard.notNull(executor, "executor");
        listenerErrors = Guard.notNull(errors, "errors");
    }

    @Override
    public Row of(PlayerId creature, PlayerId player) {
        Known remembers = known.get(creature);
        Instant now = clock.instant();
        return remembers == null ? new Row(0, 0, now) : remembers.memory().of(player.value(), now, remembers.rules());
    }

    @Override
    public void change(PlayerId creature, PlayerId player, double familiarity, double regard) {
        learn(creature, player, what -> familiarity, what -> regard);
    }

    @Override
    public Map<PlayerId, Row> remembered(PlayerId creature) {
        Known remembers = known.get(creature);
        if (remembers == null) {
            return Map.of();
        }
        Instant now = clock.instant();
        Map<PlayerId, Row> rows = new HashMap<>();
        for (UUID player : remembers.memory().rows().keySet()) {
            rows.put(PlayerId.of(player), remembers.memory().of(player, now, remembers.rules()));
        }
        return rows;
    }

    @Override
    public boolean forget(PlayerId player) {
        Instant now = clock.instant();
        synchronized (forgotten) {
            forgotten.put(player.value(), now);
            store.save(Map.copyOf(forgotten));
        }
        boolean all = true;
        for (BiConsumer<UUID, Instant> also : forgetting) {
            all &= apart(() -> also.accept(player.value(), now));
        }
        for (PlayerId creature : known.keySet()) {
            all &= apart(() -> alter(
                    creature,
                    player,
                    now,
                    before -> before.memory().rows().containsKey(player.value())
                            ? before.memory().forgetting(Map.of(player.value(), now))
                            : before.memory()));
        }
        return all;
    }

    private boolean apart(Runnable part) {
        try {
            part.run();
            return true;
        } catch (RuntimeException | Error e) {
            listenerErrors.accept("Part of what is kept about a player could not be forgotten", e);
            return false;
        }
    }

    @Override
    public void onChange(Consumer<CreatureMemory.Change> listener) {
        listeners.add(Guard.notNull(listener, "listener"));
    }

    @Override
    public View view(PlayerId creature, PlayerId player) {
        Known creatureKnown = known.get(creature);
        return creatureKnown == null
                ? View.NONE
                : creatureKnown.memory().view(player.value(), clock.instant(), creatureKnown.rules());
    }

    private void learn(
            PlayerId creature,
            PlayerId player,
            ToDoubleFunction<Learning> familiarity,
            ToDoubleFunction<Learning> regard) {
        Instant now = clock.instant();
        alter(creature, player, now, before -> {
            Learning what = before.rules().learning();
            return before.memory()
                    .change(
                            player.value(),
                            familiarity.applyAsDouble(what),
                            regard.applyAsDouble(what),
                            now,
                            before.rules());
        });
    }

    // Changes what a creature remembers about a player, saves it and tells whoever listens.
    private void alter(PlayerId creature, PlayerId player, Instant now, Function<Known, CreatureMemory> how) {
        AtomicReference<Known> old = new AtomicReference<>();
        Known after = known.computeIfPresent(creature, (id, before) -> {
            old.set(before);
            return new Known(before.role(), before.rules(), how.apply(before));
        });
        if (after == null || after.equals(old.get())) {
            return;
        }
        save.accept(creature, after.memory());
        View before = old.get().memory().view(player.value(), now, after.rules());
        CreatureMemory.Change change = new CreatureMemory.Change(
                creature,
                player,
                after.memory().of(player.value(), now, after.rules()),
                before,
                after.memory().view(player.value(), now, after.rules()));
        listeners.forEach(listener -> tell(() -> listener.accept(change)));
        if (change.after() == View.HOSTILE && before != View.HOSTILE) {
            tellGrudge(creature, player);
        }
    }

    private void tellGrudge(PlayerId creature, PlayerId player) {
        Known holder = known.get(creature);
        if (holder == null) {
            return;
        }
        Instant now = clock.instant();
        synchronized (told) {
            told.values().removeIf(at -> !now.isBefore(at.plus(GRUDGE_TOLD_EVERY)));
            if (told.putIfAbsent(new Grudge(creature, player), now) != null) {
                return;
            }
            notices.values().removeIf(at -> !now.isBefore(at.plus(ONE_NOTICE)));
            if (notices.putIfAbsent(new Notice(player, holder.role()), now) != null) {
                return;
            }
        }
        tell(() -> grudgeTeller.accept(player, holder.role()));
    }

    private void tell(Runnable news) {
        try {
            announcer.execute(() -> {
                try {
                    news.run();
                } catch (RuntimeException | LinkageError e) {
                    listenerErrors.accept("A listener to what creatures remember failed", e);
                }
            });
        } catch (RejectedExecutionException e) {
            // The server is stopping: nobody is left to tell.
        }
    }
}
