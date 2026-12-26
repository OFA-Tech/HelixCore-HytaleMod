package net.ofatech.helixcore.application.progress;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.StandingsApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.ports.StateStore;

/** Keeps every player's standings, such as karma, and moves them when the signals that are worth some fire. */
public final class StandingService implements StandingsApi {

    private final StateStore<Standing.State> store;
    private final Entries<Standing> standings;
    // signal -> standing -> amount
    private final Map<String, Map<String, Double>> rewards = new ConcurrentHashMap<>();
    private final Map<PlayerId, Standing.State> states = new ConcurrentHashMap<>();

    /** Hears a standing that moved: the player, its id and by how much. */
    @FunctionalInterface
    public interface Changed {
        void change(PlayerId player, String standingId, double by);
    }

    private volatile Changed changed = (player, standingId, by) -> {};

    public void onChange(Changed listener) {
        changed = listener;
    }

    public StandingService(Tables tables, StateStore<Standing.State> store) {
        standings = new Entries<>(tables, "standings", "Standings");
        this.store = store;
    }

    @Override
    public Subscription register(String modId, int priority, Standing standing) {
        return standings.put(
                modId, priority, Guard.notNull(standing, "standing").id(), standing);
    }

    /**
     * @return every registered standing, in id order
     */
    @Override
    public Collection<Standing> registered() {
        return List.copyOf(standings.values());
    }

    @Override
    public void reward(String signal, String standingId, double amount) {
        Map<String, Double> worth = rewards.computeIfAbsent(signal, key -> new ConcurrentHashMap<>());
        if (amount == 0) {
            worth.remove(standingId);
        } else {
            worth.put(standingId, amount);
        }
    }

    /** Called for every signal fired. */
    public void onSignal(PlayerId player, String signal, int amount) {
        Map<String, Double> worth = rewards.get(signal);
        if (worth != null && amount > 0) {
            worth.forEach((standingId, each) -> add(player, standingId, each * amount));
        }
    }

    @Override
    public double add(PlayerId player, String standingId, double amount) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                return changed(player, standingId, amount);
            }
        }
    }

    private double changed(PlayerId player, String standingId, double amount) {
        Standing standing = standings.get(standingId);
        if (standing == null) {
            return 0;
        }
        double before = of(player, standingId);
        double next = standing.clamp(before + amount);
        Standing.State state = state(player).with(standingId, next);
        states.put(player, state);
        store.save(player, state);
        if (next != before) {
            Later.run(() -> changed.change(player, standingId, next - before));
        }
        return next;
    }

    @Override
    public double of(PlayerId player, String standingId) {
        return state(player).values().getOrDefault(standingId, 0.0);
    }

    @Override
    public Optional<Standing.Rank> rank(PlayerId player, String standingId) {
        Standing standing = standings.get(standingId);
        return standing == null ? Optional.empty() : standing.rank(of(player, standingId));
    }

    /** Drops what is kept in memory for a player who left. */
    public void forget(PlayerId player) {
        states.remove(player);
    }

    private Standing.State state(PlayerId player) {
        return states.computeIfAbsent(player, store::load);
    }
}
