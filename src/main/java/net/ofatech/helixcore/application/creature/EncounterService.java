package net.ofatech.helixcore.application.creature;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.EncountersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.ports.StateStore;

/** Who fought in each running encounter, and what they are paid. */
public final class EncounterService implements EncountersApi {

    private record Claim(String reward, PlayerId player) {}

    private record Run(String encounter, String lineage, Set<PlayerId> fighters, Set<Claim> claimed) {}

    private final Entries<EncounterReward> rewards;
    private final StateStore<EncounterReward.State> store;
    private final Predicate<PlayerId> online;
    private final BiConsumer<PlayerId, String> signals;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final Clock clock;
    private final BiConsumer<String, Throwable> errors;
    private final Map<UUID, Run> runs = new ConcurrentHashMap<>();
    private final List<Consumer<Paid>> listeners = new CopyOnWriteArrayList<>();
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
     * An encounter started or loaded.
     *
     * @param lineage what it shares with every creature it spawns
     */
    public void began(UUID run, String encounter, String lineage) {
        runs.put(run, new Run(encounter, lineage, ConcurrentHashMap.newKeySet(), ConcurrentHashMap.newKeySet()));
    }

    public void ended(UUID run) {
        runs.remove(run);
    }

    /** A player hurt, or was hurt by, a creature of this lineage. */
    public void fought(String lineage, PlayerId player) {
        runs.values().stream()
                .filter(run -> run.lineage().equals(lineage))
                .forEach(run -> run.fighters().add(player));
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
                if (online.test(player)
                        && !run.claimed().contains(new Claim(key, player))
                        && claim(player, key, reward.cooldown())) {
                    run.claimed().add(new Claim(key, player));
                    signals.accept(player, "encounter:" + reward.id());
                    actions.accept(player, reward.actions());
                    paid.add(player);
                }
            } catch (RuntimeException | LinkageError e) {
                errors.accept("Could not pay " + player + " the encounter reward " + reward.id(), e);
            }
        }
        if (!paid.isEmpty()) {
            tell(new Paid(runId, run.encounter(), reward.id(), paid));
        }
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

    private void tell(Paid paid) {
        for (Consumer<Paid> listener : listeners) {
            try {
                announcer.execute(() -> {
                    try {
                        listener.accept(paid);
                    } catch (RuntimeException | LinkageError e) {
                        errors.accept("A listener to encounter rewards failed", e);
                    }
                });
            } catch (RejectedExecutionException e) {
                // The server is stopping: nobody is left to tell.
            }
        }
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
}
