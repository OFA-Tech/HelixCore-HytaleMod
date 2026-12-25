package net.ofatech.helixcore.application.need;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.AfflictionsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.need.Affliction;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.ports.StateStore;

/**
 * Moves the afflictions of the players who are online through their stages, once a second. When a player caught
 * one is saved, so it goes on worsening while they are away.
 */
public final class AfflictionService implements AfflictionsApi {

    private final StateStore<Affliction.State> store;
    private final PowersApi powers;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final NeedService.Warnings warnings;
    private final Clock clock;
    private final Entries<Affliction> afflictions;
    private final Map<PlayerId, Affliction.State> states = new ConcurrentHashMap<>();
    private final Set<PlayerId> online = ConcurrentHashMap.newKeySet();
    // The stage each "player|affliction" was last seen in, so a stage is entered once.
    private final Map<String, Integer> seen = new ConcurrentHashMap<>();
    // What the stages entered under the lock want done once it is let go.
    private final List<Runnable> later = new java.util.ArrayList<>();

    /**
     * @param store where the moment each affliction was caught is saved
     * @param powers carries what a stage makes the player carry
     * @param actions runs what happens when a stage begins
     * @param warnings tells the player when a stage begins
     * @param clock tells the time
     */
    public AfflictionService(
            Tables tables,
            StateStore<Affliction.State> store,
            PowersApi powers,
            BiConsumer<PlayerId, List<Action>> actions,
            NeedService.Warnings warnings,
            Clock clock) {
        afflictions = new Entries<>(tables, "afflictions", "Afflictions");
        this.store = store;
        this.powers = powers;
        this.actions = actions;
        this.warnings = warnings;
        this.clock = clock;
    }

    @Override
    public Subscription register(String modId, int priority, Affliction affliction) {
        return afflictions.put(
                modId, priority, Guard.notNull(affliction, "affliction").id(), affliction);
    }

    /**
     * Gives a player an affliction, from its beginning. One they already have goes on as it was.
     *
     * @return whether they caught it now
     */
    @Override
    public boolean afflict(PlayerId player, String afflictionId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!afflictions.containsKey(afflictionId)
                        || state(player).since().containsKey(afflictionId)) {
                    return false;
                }
                save(player, state(player).with(afflictionId, clock.millis()));
                step(player, afflictions.get(afflictionId), false);
            }
            drain();
        }
        return true;
    }

    /**
     * Ends an affliction of a player, at whatever stage it is.
     *
     * @return whether they had it
     */
    @Override
    public boolean cure(PlayerId player, String afflictionId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!state(player).since().containsKey(afflictionId)) {
                    return false;
                }
                end(player, afflictionId);
                return true;
            }
        }
    }

    /**
     * @return the stage of an affliction the player is in
     */
    @Override
    public Optional<Affliction.Stage> stage(PlayerId player, String afflictionId) {
        Affliction affliction = afflictions.get(afflictionId);
        Long since = state(player).since().get(afflictionId);
        if (affliction == null || since == null) {
            return Optional.empty();
        }
        return affliction.stageAfter(Duration.ofMillis(clock.millis() - since)).map(affliction.stages()::get);
    }

    /**
     * Starts watching a player who joined. The stage they are in gives what it gives again, quietly: its
     * warning and its {@code onEnter} do not run a second time, so leaving and joining repeats nothing. A stage
     * that ends the affliction always runs; another that began and passed while they were away never did.
     */
    public void load(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                online.add(player);
                afflictions.values().forEach(affliction -> Later.guarded(() -> step(player, affliction, true)));
            }
            drain();
        }
    }

    /**
     * @return what the player suffers from now: each affliction's name with the name of the stage it is in
     */
    public Map<String, String> current(PlayerId player) {
        Map<String, String> found = new java.util.TreeMap<>();
        for (Affliction affliction : List.copyOf(afflictions.values())) {
            stage(player, affliction.id()).ifPresent(stage -> found.put(affliction.name(), stage.name()));
        }
        return found;
    }

    /** Drops what is kept in memory for a player who left. */
    public synchronized void forget(PlayerId player) {
        online.remove(player);
        states.remove(player);
        seen.keySet().removeIf(key -> key.startsWith(player.value() + "|"));
    }

    /** Called every second. */
    public void tick() {
        try (var _ = Later.hold()) {
            synchronized (this) {
                for (PlayerId player : online) {
                    afflictions.values().forEach(affliction -> Later.guarded(() -> step(player, affliction, false)));
                }
            }
            drain();
        }
    }

    // Runs what the stages entered asked for, outside the lock: an action may fire a signal, and whoever
    // hears it may come back here.
    private void drain() {
        List<Runnable> run;
        synchronized (this) {
            run = List.copyOf(later);
            later.clear();
        }
        run.forEach(Later::run);
    }

    private void step(PlayerId player, Affliction affliction, boolean quiet) {
        Long since = state(player).since().get(affliction.id());
        if (since == null) {
            return;
        }
        Optional<Integer> now = affliction.stageAfter(Duration.ofMillis(clock.millis() - since));
        String key = player.value() + "|" + affliction.id();
        if (now.isEmpty() || now.get().equals(seen.get(key))) {
            return;
        }
        seen.put(key, now.get());
        Affliction.Stage stage = affliction.stages().get(now.get());
        give(player, affliction);
        // A stage that ends the affliction cannot repeat, so it always runs: death by venom waits for nobody.
        boolean silent = quiet && !stage.ends();
        if (!silent && !stage.warning().isEmpty()) {
            Later.run(() -> warnings.post(player, affliction.name(), stage.warning()));
        }
        if (!silent && !stage.onEnter().isEmpty()) {
            later.add(() -> actions.accept(player, stage.onEnter()));
        }
        if (stage.ends()) {
            end(player, affliction.id());
        }
    }

    private void end(PlayerId player, String afflictionId) {
        save(player, state(player).without(afflictionId));
        seen.remove(player.value() + "|" + afflictionId);
        Later.run(() -> Newest.give(
                () -> gives(player, afflictionId), gives -> powers.set(player, source(afflictionId), gives)));
    }

    private void give(PlayerId player, Affliction affliction) {
        Later.run(() -> Newest.give(
                () -> gives(player, affliction.id()), gives -> powers.set(player, source(affliction.id()), gives)));
    }

    private synchronized List<Contribution> gives(PlayerId player, String afflictionId) {
        Integer stage = seen.get(player.value() + "|" + afflictionId);
        Affliction affliction = afflictions.get(afflictionId);
        return stage == null || affliction == null
                ? List.of()
                : affliction.stages().get(stage).carries();
    }

    private static String source(String afflictionId) {
        return "affliction:" + afflictionId;
    }

    private Affliction.State state(PlayerId player) {
        return states.computeIfAbsent(player, store::load);
    }

    private void save(PlayerId player, Affliction.State next) {
        states.put(player, next);
        store.save(player, next);
    }
}
