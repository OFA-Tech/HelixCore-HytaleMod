package net.ofatech.helixcore.application.summon;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.SummonsApi;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Summoner;

public final class SummonService implements SummonsApi {

    private static final String KILL = "kill:";

    private final Summoner summoner;
    private final StateStore<Summon.State> store;
    private final BiConsumer<PlayerId, String> signal;
    private final Clock clock;
    private final Map<String, Summon> summons = new ConcurrentHashMap<>();
    private final Map<PlayerId, Summon.State> states = new ConcurrentHashMap<>();
    private final Map<PlayerId, Kill> lastKills = new HashMap<>();

    /** The role of what a player killed last, and when. */
    private record Kill(String role, Instant at) {}

    /**
     * @param summoner puts summons in the world
     * @param store where what players own is saved
     * @param signal receives {@code capture:<id>}
     * @param clock the time
     */
    public SummonService(
            Summoner summoner, StateStore<Summon.State> store, BiConsumer<PlayerId, String> signal, Clock clock) {
        this.summoner = summoner;
        this.store = store;
        this.signal = signal;
        this.clock = clock;
    }

    @Override
    public void register(Summon summon) {
        summons.put(Guard.notNull(summon, "summon").id(), summon);
    }

    public Collection<Summon> registered() {
        return new TreeMap<>(summons).values();
    }

    /** Called for every signal fired: remembers what a player killed last, so they can capture it. */
    public synchronized void onSignal(PlayerId player, String name) {
        if (name.startsWith(KILL)) {
            lastKills.put(player, new Kill(name.substring(KILL.length()), clock.instant()));
        }
    }

    @Override
    public Result<Summon> give(PlayerId player, String summonId) {
        Summon summon = summonId == null ? null : summons.get(summonId);
        if (summon == null) {
            return unknown(summonId);
        }
        synchronized (this) {
            int owned = state(player).owned().getOrDefault(summon.id(), 0);
            if (owned >= summon.max()) {
                return Result.failure(Error.conflict(
                        "Summon.Full", "You cannot own more than " + summon.max() + " of " + summon.name() + "."));
            }
            Summon.State next = state(player).with(summon.id(), owned + 1);
            states.put(player, next);
            store.save(player, next);
        }
        signal.accept(player, "capture:" + summon.id());
        return Result.success(summon);
    }

    @Override
    public Result<Summon> captureRecent(PlayerId player) {
        Summon summon;
        synchronized (this) {
            Kill kill = lastKills.get(player);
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
                return Result.failure(Error.notFound("Summon.NothingToCapture", "There is nothing here to capture."));
            }
        }
        Result<Summon> given = give(player, summon.id());
        if (given.isSuccess()) {
            // One capture per kill.
            synchronized (this) {
                lastKills.remove(player);
            }
        }
        return given;
    }

    @Override
    public synchronized Result<Summon> call(PlayerId player, String summonId) {
        Summon summon = summonId == null ? null : summons.get(summonId);
        if (summon == null) {
            return unknown(summonId);
        }
        int owned = state(player).owned().getOrDefault(summon.id(), 0);
        if (summoner.active(player, summon.id()) >= owned) {
            return Result.failure(Error.forbidden(
                    "Summon.NotOwned",
                    owned == 0
                            ? "You own no " + summon.name() + "."
                            : "All your " + summon.name() + " are already out."));
        }
        return summoner.spawn(player, summon.id(), summon.role())
                ? Result.success(summon)
                : Result.failure(Error.conflict("Summon.CannotSpawn", summon.name() + " could not be called here."));
    }

    @Override
    public void dismiss(PlayerId player) {
        summoner.dismiss(player);
    }

    @Override
    public Map<String, Integer> owned(PlayerId player) {
        return new TreeMap<>(state(player).owned());
    }

    /** Sends a leaving player's summons away and drops what is kept in memory for them. */
    public synchronized void forget(PlayerId player) {
        summoner.dismiss(player);
        states.remove(player);
        lastKills.remove(player);
    }

    private Summon.State state(PlayerId player) {
        return states.computeIfAbsent(Guard.notNull(player, "player"), store::load);
    }

    private static Result<Summon> unknown(String summonId) {
        return Result.failure(Error.notFound("Summon.Unknown", "There is no summon " + summonId + "."));
    }
}
