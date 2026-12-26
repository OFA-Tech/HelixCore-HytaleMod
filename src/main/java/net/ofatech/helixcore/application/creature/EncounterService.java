package net.ofatech.helixcore.application.creature;

import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.EncountersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.creature.EncounterScale;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.EncounterWorld;
import net.ofatech.helixcore.domain.ports.StateStore;

/** Who fought in each running encounter, and what they are paid. */
public final class EncounterService implements EncountersApi {

    private record Claim(String reward, PlayerId player) {}

    private record Run(
            String encounter,
            String lineage,
            Home.Spot at,
            Set<PlayerId> fighters,
            Set<Claim> claimed,
            AtomicBoolean beaten) {}

    private final Entries<EncounterReward> rewards;
    private final Entries<EncounterScale> scales;
    private final List<Consumer<Beaten>> beatenListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<Phase>> phaseListeners = new CopyOnWriteArrayList<>();
    private volatile Consumer<String> beatenFlag = name -> {};
    private final StateStore<EncounterReward.State> store;
    private final Predicate<PlayerId> online;
    private final BiConsumer<PlayerId, String> signals;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final Clock clock;
    private final BiConsumer<String, Throwable> errors;
    private final Map<UUID, Run> runs = new ConcurrentHashMap<>();
    private final List<Consumer<Paid>> listeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<Running>> startListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<Running>> endListeners = new CopyOnWriteArrayList<>();
    private volatile EncounterWorld world;
    private volatile Executor announcer = Runnable::run;

    /**
     * @param store when each player was last paid
     * @param online whether a player is on the server
     * @param signals fires a signal for a player
     * @param actions runs a reward's actions for a player
     * @param errors receives what went wrong for one player or listener
     */
    public EncounterService(
            Tables tables,
            StateStore<EncounterReward.State> store,
            Predicate<PlayerId> online,
            BiConsumer<PlayerId, String> signals,
            BiConsumer<PlayerId, List<Action>> actions,
            Clock clock,
            BiConsumer<String, Throwable> errors) {
        rewards = new Entries<>(tables, "encounter-rewards", "Encounter rewards");
        scales = new Entries<>(tables, "encounter-scales", "Encounter scaling");
        this.store = store;
        this.online = online;
        this.signals = signals;
        this.actions = actions;
        this.clock = clock;
        this.errors = errors;
    }

    /**
     * @param executor tells listeners, one task at a time, in order
     */
    public void announce(Executor executor) {
        announcer = Guard.notNull(executor, "executor");
    }

    /**
     * @param world where encounters run
     */
    public void world(EncounterWorld world) {
        this.world = Guard.notNull(world, "world");
    }

    /**
     * An encounter started or loaded.
     *
     * @param lineage what it shares with every creature it spawns
     */
    public void began(UUID run, String encounter, String lineage, Home.Spot at) {
        runs.put(
                run,
                new Run(
                        encounter,
                        lineage,
                        at,
                        ConcurrentHashMap.newKeySet(),
                        ConcurrentHashMap.newKeySet(),
                        new AtomicBoolean()));
        tell(startListeners, new Running(run, encounter, at));
    }

    public void ended(UUID run) {
        Run ended = runs.remove(run);
        if (ended != null) {
            tell(endListeners, new Running(run, ended.encounter(), ended.at()));
        }
    }

    /** Whether creatures of this lineage belong to an encounter that is running. */
    public boolean isRunning(String lineage) {
        return runs.values().stream().anyMatch(run -> run.lineage().equals(lineage));
    }

    /** A player hurt, or was hurt by, a creature of this lineage. */
    public void fought(String lineage, PlayerId player) {
        runs.values().stream()
                .filter(run -> run.lineage().equals(lineage))
                .forEach(run -> run.fighters().add(player));
    }

    /**
     * A creature of a player's hurt a creature of this lineage: the owner fought too, in each run that has them near.
     *
     * @param around the players a run counts as around it; the owner fights in it only as one of them
     */
    public void foughtThrough(String lineage, PlayerId owner, Function<UUID, Collection<UUID>> around) {
        runs.entrySet().stream()
                .filter(run -> run.getValue().lineage().equals(lineage)
                        && around.apply(run.getKey()).contains(owner.value()))
                .forEach(run -> run.getValue().fighters().add(owner));
    }

    /**
     * A blow between two things in a world, and who it makes a fighter.
     *
     * @param hitter the player who struck, or null for a creature
     * @param victim the player who was hurt, or null for a creature
     * @param hitterLineage the spawn lineage of a creature that struck, or null
     * @param victimLineage the spawn lineage of a creature that was hurt, or null
     * @param master whose the creature that struck is, or null; asked only for a creature on a creature
     */
    public void struck(
            UUID hitter,
            UUID victim,
            String hitterLineage,
            String victimLineage,
            Supplier<UUID> master,
            Function<UUID, Collection<UUID>> around) {
        if (hitter != null && victim != null) {
            return;
        }
        if (hitter != null) {
            if (victimLineage != null) {
                fought(victimLineage, PlayerId.of(hitter));
            }
        } else if (victim != null) {
            if (hitterLineage != null) {
                fought(hitterLineage, PlayerId.of(victim));
            }
        } else if (victimLineage != null) {
            UUID owner = master.get();
            if (owner != null) {
                foughtThrough(victimLineage, PlayerId.of(owner), around);
            }
        }
    }

    public void healed(PlayerId healer, PlayerId healed) {
        runs.values().stream()
                .filter(run -> run.fighters().contains(healed))
                .forEach(run -> run.fighters().add(healer));
    }

    /** Pays everyone who fought in a run and may be paid. */
    public void pay(UUID runId, String name) {
        Run run = runs.get(runId);
        if (run == null) {
            return;
        }
        String key = name.toLowerCase(Locale.ROOT);
        EncounterReward reward =
                rewards.getOrDefault(key, new EncounterReward(name, List.of(), EncounterReward.DEFAULT_COOLDOWN));
        Set<PlayerId> paid = new HashSet<>();
        for (PlayerId player : run.fighters()) {
            try {
                if (!run.claimed().contains(new Claim(key, player))
                        && payOne(player, reward, "encounter:" + reward.id())) {
                    run.claimed().add(new Claim(key, player));
                    paid.add(player);
                }
            } catch (RuntimeException | LinkageError e) {
                errors.accept("Could not pay " + player + " the encounter reward " + reward.id(), e);
            }
        }
        if (!paid.isEmpty()) {
            tell(listeners, new Paid(runId, run.encounter(), reward.id(), paid));
        }
    }

    /**
     * Pays one player, if they are online and the reward's wait since their last time is over.
     *
     * @param signal fired for a player who is paid
     * @return whether they were paid
     */
    public boolean payOne(PlayerId player, EncounterReward reward, String signal) {
        return payOne(player, reward, signal, () -> {});
    }

    /** @param tooSoon run instead of paying when their wait is not over yet */
    public boolean payOne(PlayerId player, EncounterReward reward, String signal, Runnable tooSoon) {
        if (!online.test(player)) {
            return false;
        }
        if (!claim(player, reward.id().toLowerCase(Locale.ROOT), reward.cooldown())) {
            tooSoon.run();
            return false;
        }
        signals.accept(player, signal);
        actions.accept(player, reward.actions());
        return true;
    }

    // Saved before anything is given, so an error halfway cannot be used to be paid twice.
    private synchronized boolean claim(PlayerId player, String key, Duration cooldown) {
        Map<String, Long> times = new HashMap<>(store.load(player).paid());
        Long last = times.get(key);
        long now = clock.millis();
        if (last != null && now - last < cooldown.toMillis()) {
            return false;
        }
        times.put(key, now);
        store.save(player, new EncounterReward.State(times));
        return true;
    }

    private <T> void tell(List<Consumer<T>> told, T news) {
        for (Consumer<T> listener : told) {
            try {
                announcer.execute(() -> {
                    try {
                        listener.accept(news);
                    } catch (RuntimeException | LinkageError e) {
                        errors.accept("A listener to encounters failed", e);
                    }
                });
            } catch (RejectedExecutionException e) {
                // The server is stopping: nobody is left to tell.
            }
        }
    }

    /**
     * @param flag raises a flag of the server
     */
    public void beatenFlag(Consumer<String> flag) {
        beatenFlag = Guard.notNull(flag, "flag");
    }

    /** A run's file said the fight was won. */
    public void beaten(UUID runId) {
        Run run = runs.get(runId);
        if (run == null || !run.beaten().compareAndSet(false, true)) {
            return;
        }
        tell(beatenListeners, new Beaten(runId, run.encounter(), run.fighters()));
        try {
            beatenFlag.accept("beaten:" + run.encounter());
        } catch (RuntimeException | LinkageError e) {
            errors.accept("Could not raise the flag for beating " + run.encounter(), e);
        }
    }

    /** A run's file said the fight reached a phase. */
    public void phase(UUID runId, String phase) {
        Run run = runs.get(runId);
        if (run != null) {
            tell(phaseListeners, new Phase(runId, run.encounter(), phase));
        }
    }

    /** What a creature appearing now grows by. */
    public record Growth(String encounter, int extra) {}

    /** A creature grows once: what it saved is used again, and only a creature with nothing saved is measured. */
    public static <G> Optional<G> once(Optional<G> saved, Supplier<Optional<G>> grow, Consumer<G> keep) {
        return saved.or(() -> {
            Optional<G> grown = grow.get();
            grown.ifPresent(keep);
            return grown;
        });
    }

    /**
     * @param lineage what a creature shares with the encounter that spawned it
     * @param members how many players are in a run now
     * @return the players beyond the first that it grows by; empty if it does not grow
     */
    public Optional<Growth> growth(String lineage, ToIntFunction<UUID> members) {
        for (var run : runs.entrySet()) {
            String encounter = run.getValue().encounter();
            EncounterScale scale = scales.get(encounter);
            if (scale != null && run.getValue().lineage().equals(lineage)) {
                int extra = Math.clamp(members.applyAsInt(run.getKey()) - 1L, 0, scale.most());
                return Optional.of(new Growth(encounter, extra));
            }
        }
        return Optional.empty();
    }
    /**
     * @return what a creature of an encounter has on top, for that many extra players
     */
    public List<Contribution> scaling(String encounter, int extra) {
        EncounterScale scale = scales.get(encounter);
        return scale == null ? List.of() : scale.at(extra);
    }

    @Override
    public void onBeaten(Consumer<Beaten> listener) {
        beatenListeners.add(Guard.notNull(listener, "listener"));
    }

    @Override
    public void onPhase(Consumer<Phase> listener) {
        phaseListeners.add(Guard.notNull(listener, "listener"));
    }

    @Override
    public CompletableFuture<Boolean> setPhase(UUID run, String state) {
        Run running = runs.get(run);
        return running == null
                ? CompletableFuture.completedFuture(false)
                : world.phase(run, running.at().world(), state);
    }

    @Override
    public Subscription scale(String modId, int priority, EncounterScale scale) {
        return scales.put(modId, priority, scale.encounter(), scale);
    }

    @Override
    public List<String> installed() {
        return world.installed().stream().sorted().toList();
    }

    @Override
    public CompletableFuture<Optional<UUID>> start(String encounter, Home.Spot at) {
        return world.installed().contains(encounter)
                ? world.start(encounter, at)
                : CompletableFuture.completedFuture(Optional.empty());
    }

    @Override
    public CompletableFuture<Boolean> stop(UUID run) {
        Run running = runs.get(run);
        return running == null
                ? CompletableFuture.completedFuture(false)
                : world.stop(run, running.at().world());
    }

    @Override
    public List<Running> running() {
        return runs.entrySet().stream()
                .map(run -> new Running(
                        run.getKey(), run.getValue().encounter(), run.getValue().at()))
                .sorted(Comparator.comparing(Running::encounter).thenComparing(Running::run))
                .toList();
    }

    @Override
    public void onStart(Consumer<Running> listener) {
        startListeners.add(Guard.notNull(listener, "listener"));
    }

    @Override
    public void onEnd(Consumer<Running> listener) {
        endListeners.add(Guard.notNull(listener, "listener"));
    }

    @Override
    public Subscription reward(String modId, int priority, EncounterReward reward) {
        return rewards.put(modId, priority, reward.id(), reward);
    }

    @Override
    public Set<PlayerId> fighters(UUID run) {
        Run running = runs.get(run);
        return running == null ? Set.of() : Set.copyOf(running.fighters());
    }

    @Override
    public void onReward(Consumer<Paid> listener) {
        listeners.add(Guard.notNull(listener, "listener"));
    }

    /** Whether stopping a run takes this entity with it: it came from that run and is not a player. */
    public static boolean goesWith(String run, String lineage, boolean player) {
        return run.equals(lineage) && !player;
    }
}
