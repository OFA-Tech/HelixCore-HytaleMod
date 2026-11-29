package net.ofatech.helixcore.application.need;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.AfflictionsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.need.Affliction;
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
    private final Map<String, Affliction> afflictions = new ConcurrentHashMap<>();
    private final Map<PlayerId, Affliction.State> states = new ConcurrentHashMap<>();
    private final Set<PlayerId> online = ConcurrentHashMap.newKeySet();
    // The stage each "player|affliction" was last seen in, so a stage is entered once.
    private final Map<String, Integer> seen = new ConcurrentHashMap<>();

    /**
     * @param store where the moment each affliction was caught is saved
     * @param powers carries what a stage makes the player carry
     * @param actions runs what happens when a stage begins
     * @param warnings tells the player when a stage begins
     * @param clock tells the time
     */
    public AfflictionService(
            StateStore<Affliction.State> store,
            PowersApi powers,
            BiConsumer<PlayerId, List<Action>> actions,
            NeedService.Warnings warnings,
            Clock clock) {
        this.store = store;
        this.powers = powers;
        this.actions = actions;
        this.warnings = warnings;
        this.clock = clock;
    }

    @Override
    public void register(Affliction affliction) {
        afflictions.put(Guard.notNull(affliction, "affliction").id(), affliction);
    }

    /**
     * Gives a player an affliction, from its beginning. One they already have goes on as it was.
     *
     * @return whether they caught it now
     */
    @Override
    public synchronized boolean afflict(PlayerId player, String afflictionId) {
        if (!afflictions.containsKey(afflictionId) || state(player).since().containsKey(afflictionId)) {
            return false;
        }
        save(player, state(player).with(afflictionId, clock.millis()));
        step(player, afflictions.get(afflictionId));
        return true;
    }

    /**
     * Ends an affliction of a player, at whatever stage it is.
     *
     * @return whether they had it
     */
    @Override
    public synchronized boolean cure(PlayerId player, String afflictionId) {
        if (!state(player).since().containsKey(afflictionId)) {
            return false;
        }
        end(player, afflictionId);
        return true;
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

    /** Starts watching a player who joined, and catches up on the stages that began while they were away. */
    public synchronized void load(PlayerId player) {
        online.add(player);
        afflictions.values().forEach(affliction -> step(player, affliction));
    }

    /** Drops what is kept in memory for a player who left. */
    public synchronized void forget(PlayerId player) {
        online.remove(player);
        states.remove(player);
        seen.keySet().removeIf(key -> key.startsWith(player.value() + "|"));
    }

    /** Called every second. */
    public synchronized void tick() {
        for (PlayerId player : online) {
            afflictions.values().forEach(affliction -> step(player, affliction));
        }
    }

    private void step(PlayerId player, Affliction affliction) {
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
        powers.set(player, source(affliction.id()), stage.carries());
        if (!stage.warning().isEmpty()) {
            warnings.post(player, affliction.name(), stage.warning());
        }
        if (!stage.onEnter().isEmpty()) {
            actions.accept(player, stage.onEnter());
        }
        if (stage.ends()) {
            end(player, affliction.id());
        }
    }

    private void end(PlayerId player, String afflictionId) {
        save(player, state(player).without(afflictionId));
        seen.remove(player.value() + "|" + afflictionId);
        powers.set(player, source(afflictionId), List.of());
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
