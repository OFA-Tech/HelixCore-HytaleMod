package net.ofatech.helixcore.application.summon;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.SummonsApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Summoner;

public final class SummonService implements SummonsApi {

    private static final String KILL = "kill:";

    private final Summoner summoner;
    private final StateStore<Summon.State> store;
    private final BiConsumer<PlayerId, String> signal;
    private final Clock clock;
    private final Entries<Summon> summons;
    private final Map<PlayerId, Summon.State> states = new ConcurrentHashMap<>();
    private final Map<PlayerId, Kill> lastKills = new HashMap<>();
    private static final String PARTNER = "partner:";
    // "player|summon" of every owner carrying what a partner out gives, so it is given and taken once.
    private final java.util.Set<String> carrying = ConcurrentHashMap.newKeySet();
    private volatile PowersApi powers;
    private volatile Energy energy;
    private volatile NeedService.Warnings warnings;

    /** The role of what a player killed last, and when. */
    private record Kill(String role, Instant at) {}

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
        this.summoner = summoner;
        this.store = store;
        this.signal = signal;
        this.clock = clock;
    }

    @Override
    public Subscription register(String modId, int priority, Summon summon) {
        Subscription added =
                summons.put(modId, priority, Guard.notNull(summon, "summon").id(), summon);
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
        summoner.tick();
        if (powers == null) {
            return;
        }
        for (PlayerId player : List.copyOf(states.keySet())) {
            runner.accept(player, () -> settle(player));
        }
    }

    private synchronized void settle(PlayerId player) {
        for (Summon summon : registered()) {
            Summon.Bond bond = summon.bond();
            if (bond.gives().isEmpty() && bond.upkeep().isEmpty()) {
                continue;
            }
            int active = summoner.active(player, summon.id());
            if (active > 0 && bond.upkeep().isPresent()) {
                Cost cost = bond.upkeep().get();
                double due = cost.amount() * active;
                if (energy.available(player, cost.resource()) < due) {
                    summoner.dismiss(player);
                    warnings.post(player, summon.name(), "You cannot keep it at your side any longer.");
                    active = 0;
                } else {
                    energy.spend(player, cost.resource(), due);
                }
            }
            String key = player.value() + "|" + summon.id();
            if (active > 0) {
                if (carrying.add(key)) {
                    powers.set(player, PARTNER + summon.id(), bond.gives());
                }
            } else if (carrying.remove(key)) {
                powers.set(player, PARTNER + summon.id(), List.of());
            }
        }
    }

    public Collection<Summon> registered() {
        return summons.values();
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
        summoner.passive(player, false);
        carrying.removeIf(key -> key.startsWith(player.value() + "|"));
        states.remove(player);
        lastKills.remove(player);
    }

    private Summon.State state(PlayerId player) {
        return states.computeIfAbsent(Guard.notNull(player, "player"), store::load);
    }

    private static Result<Summon> unknown(String summonId) {
        return Result.failure(Error.notFound("Summon.Unknown", "There is no summon " + summonId + "."));
    }

    // The leash is that of the summon in use, which need not be the one just registered.
    private void bind(String summonId) {
        Summon used = summons.get(summonId);
        if (used != null) {
            summoner.bind(used.id(), used.bond().leash(), used.bond().sharedDamage());
        }
    }
}
