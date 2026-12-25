package net.ofatech.helixcore.application.summon;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.IndividualsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.SummonsApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.IndividualStore;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Summoner;

public final class SummonService implements SummonsApi, IndividualsApi {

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

    private final Map<UUID, Individual> records = new LinkedHashMap<>();
    private final List<Consumer<IndividualsApi.Change>> listeners = new CopyOnWriteArrayList<>();
    private IndividualStore individuals;
    private IntSupplier perPlayer;
    private IntSupplier perServer;
    private Executor news;
    private BiConsumer<String, Throwable> errors;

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
                        "Summon.Full",
                        Text.key("helixcore.refusal.summon_full", "You cannot own more than {max} of {name}.")
                                .with("max", summon.max(), "name", summon.name())));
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
                return Result.failure(Error.notFound(
                        "Summon.NothingToCapture",
                        Text.key("helixcore.refusal.summon_nothing", "There is nothing here to capture.")));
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
        int owned = state(player).owned().getOrDefault(summon.id(), 0) - lost(player, summon.id());
        List<Individual> named = of(player).stream()
                .filter(individual -> individual.summonId().equals(summon.id()))
                .toList();
        List<Summoner.Out> out = summoner.out(player, summon.id());
        List<Summoner.Out> unnamed =
                out.stream().filter(body -> body.record() == null).toList();
        if (unnamed.size() >= owned - named.size() || out.size() >= owned) {
            Optional<Summoner.Out> unloaded =
                    unnamed.stream().filter(body -> !body.present()).findFirst();
            if (unloaded.isEmpty()) {
                // Calling the kind also calls a named one that is not there.
                Optional<Individual> away = named.stream()
                        .filter(individual ->
                                out.stream().noneMatch(body -> individual.id().equals(body.record()) && body.present()))
                        .findFirst();
                if (away.isPresent()) {
                    Result<Individual> called = call(player, away.get().id());
                    return called.isSuccess() ? Result.success(summon) : Result.failure(called.error());
                }
                return notOwned(summon, owned);
            }
            summoner.dismiss(player, unloaded.get().body());
        }
        return spawn(player, summon, UUID.randomUUID(), null, null)
                ? Result.success(summon)
                : cannotSpawn(summon.name());
    }

    /**
     * What makes named summons possible; without it there are none.
     *
     * @param news where listeners are told
     */
    public synchronized void records(
            IndividualStore store,
            IntSupplier perPlayer,
            IntSupplier perServer,
            Executor news,
            BiConsumer<String, Throwable> errors) {
        this.individuals = store;
        this.perPlayer = perPlayer;
        this.perServer = perServer;
        this.news = news;
        this.errors = errors;
        // A name from disk is checked like a new one; one that fails is not shown.
        store.load()
                .forEach(individual -> records.put(
                        individual.id(),
                        individual.name() == null
                                ? individual
                                : individual.named(
                                        Individual.clean(individual.name()).orElse(null))));
    }

    // Records that cannot be read but say they are this player's; with a summon, only those of that kind.
    private int lost(PlayerId owner, String summonId) {
        return individuals == null
                ? 0
                : (int) individuals.broken().values().stream()
                        .filter(one -> owner.value().equals(one.player()))
                        .filter(one -> summonId == null || summonId.equals(one.summonId()))
                        .count();
    }

    @Override
    public synchronized List<Individual> of(PlayerId owner) {
        return owner == null
                ? List.of()
                : records.values().stream()
                        .filter(individual -> individual.owner().equals(owner.value()))
                        .toList();
    }

    @Override
    public synchronized List<Individual> all() {
        return List.copyOf(records.values());
    }

    @Override
    public synchronized Optional<Individual> find(UUID id) {
        return Optional.ofNullable(records.get(id));
    }

    @Override
    public synchronized Damaged damaged() {
        if (individuals == null) {
            return new Damaged(0, 0);
        }
        var broken = individuals.broken();
        return new Damaged(broken.size(), (int)
                broken.values().stream().filter(one -> one.player() == null).count());
    }

    @Override
    public Subscription listen(Consumer<IndividualsApi.Change> listener) {
        listeners.add(Guard.notNull(listener, "listener"));
        return () -> listeners.remove(listener);
    }

    /** Whether this record has a body in the world now. */
    public boolean isOut(Individual individual) {
        return summoner.out(PlayerId.of(individual.owner()), individual.summonId()).stream()
                .anyMatch(body -> individual.id().equals(body.record()) && body.present());
    }

    @Override
    public synchronized Result<Individual> name(PlayerId owner, String summonId, String name) {
        if (owner == null) {
            return noRecord();
        }
        Summon summon = summonId == null ? null : summons.get(summonId);
        if (summon == null) {
            return Result.failure(unknown(summonId).error());
        }
        Optional<String> clean = Individual.clean(name);
        if (clean.isEmpty()) {
            return badName();
        }
        int free = state(owner).owned().getOrDefault(summon.id(), 0)
                - (int) of(owner).stream()
                        .filter(individual -> individual.summonId().equals(summon.id()))
                        .count()
                - lost(owner, summon.id());
        if (free <= 0) {
            return Result.failure(Error.conflict(
                    "Individual.NoneToName",
                    Text.key("helixcore.refusal.creature_none_to_name", "You have no {name} without a name.")
                            .with("name", summon.name())));
        }
        if (of(owner).size() + lost(owner, null) >= perPlayer.getAsInt()
                || records.size() + damaged().records() >= perServer.getAsInt()) {
            return Result.failure(Error.conflict(
                    "Individual.Full",
                    Text.key("helixcore.refusal.creature_full", "No more creatures can be given a name.")));
        }
        Individual made = new Individual(UUID.randomUUID(), owner.value(), summon.id(), clean.get(), null);
        if (!individuals.save(made)) {
            return notSaved();
        }
        records.put(made.id(), made);
        // A name takes one of the owned ones, so one unnamed body too many goes back.
        List<Summoner.Out> unnamed = summoner.out(owner, summon.id()).stream()
                .filter(body -> body.record() == null)
                .toList();
        if (unnamed.size() >= free) {
            unnamed.stream()
                    .filter(body -> !body.present())
                    .findFirst()
                    .or(() -> unnamed.stream().findFirst())
                    .ifPresent(body -> summoner.dismiss(owner, body.body()));
        }
        tell(IndividualsApi.Change.Kind.MADE, made);
        return Result.success(made);
    }

    @Override
    public synchronized Result<Individual> rename(PlayerId owner, UUID id, String name) {
        Individual found = owned(owner, id);
        if (found == null) {
            return noRecord();
        }
        Optional<String> clean = Individual.clean(name);
        return clean.isEmpty() ? badName() : renamed(found, clean.get());
    }

    @Override
    public synchronized Result<Individual> resetName(UUID id) {
        Individual found = records.get(id);
        return found == null ? noRecord() : renamed(found, null);
    }

    @Override
    public synchronized Result<Individual> call(PlayerId owner, UUID id) {
        Individual found = owned(owner, id);
        if (found == null) {
            return noRecord();
        }
        Summon summon = summons.get(found.summonId());
        if (summon == null) {
            return Result.failure(unknown(found.summonId()).error());
        }
        List<Summoner.Out> out = summoner.out(owner, summon.id());
        List<Summoner.Out> mine =
                out.stream().filter(body -> id.equals(body.record())).toList();
        if (mine.stream().anyMatch(Summoner.Out::present)) {
            return Result.failure(Error.conflict(
                    "Individual.AlreadyOut", Text.key("helixcore.refusal.creature_out", "It is already out.")));
        }
        int owned = state(owner).owned().getOrDefault(summon.id(), 0) - lost(owner, summon.id());
        Summoner.Out replaced = null;
        if (mine.isEmpty() && out.size() >= owned) {
            replaced = out.stream().filter(body -> !body.present()).findFirst().orElse(null);
            if (replaced == null) {
                return Result.failure(notOwned(summon, owned).error());
            }
        }
        Individual next = found.calling(UUID.randomUUID());
        if (!individuals.save(next)) {
            return notSaved();
        }
        records.put(id, next);
        mine.forEach(body -> summoner.dismiss(owner, body.body()));
        if (replaced != null) {
            summoner.dismiss(owner, replaced.body());
        }
        if (!spawn(owner, summon, next.body(), id, next.name())) {
            Individual away = next.calling(null);
            individuals.save(away);
            records.put(id, away);
            return Result.failure(cannotSpawn(summon.name()).error());
        }
        return Result.success(next);
    }

    @Override
    public synchronized Result<Individual> sendAway(PlayerId owner, UUID id) {
        Individual found = owned(owner, id);
        if (found == null) {
            return noRecord();
        }
        dismissBodies(found);
        return Result.success(found);
    }

    @Override
    public synchronized Result<Individual> release(PlayerId owner, UUID id) {
        Individual found = owned(owner, id);
        if (found == null) {
            return noRecord();
        }
        if (!individuals.delete(id)) {
            return notSaved();
        }
        records.remove(id);
        dismissBodies(found);
        tell(IndividualsApi.Change.Kind.ENDED, found);
        return Result.success(found);
    }

    private boolean spawn(PlayerId owner, Summon summon, UUID body, UUID record, String name) {
        return summoner.spawn(owner, new Summoner.Call(summon.id(), summon.role(), body, record, name));
    }

    private void dismissBodies(Individual individual) {
        PlayerId owner = PlayerId.of(individual.owner());
        summoner.out(owner, individual.summonId()).stream()
                .filter(body -> individual.id().equals(body.record()))
                .forEach(body -> summoner.dismiss(owner, body.body()));
    }

    private Result<Individual> renamed(Individual found, String name) {
        Individual next = found.named(name);
        if (Objects.equals(found, next)) {
            return Result.success(found);
        }
        if (!individuals.save(next)) {
            return notSaved();
        }
        records.put(next.id(), next);
        summoner.rename(PlayerId.of(next.owner()), next.id(), name);
        tell(IndividualsApi.Change.Kind.CHANGED, next);
        return Result.success(next);
    }

    private Individual owned(PlayerId owner, UUID id) {
        Individual found = records.get(id);
        return owner != null && found != null && found.owner().equals(owner.value()) ? found : null;
    }

    private void tell(IndividualsApi.Change.Kind kind, Individual individual) {
        IndividualsApi.Change change = new IndividualsApi.Change(kind, individual);
        try {
            news.execute(() -> {
                for (Consumer<IndividualsApi.Change> listener : listeners) {
                    try {
                        listener.accept(change);
                    } catch (RuntimeException | LinkageError e) {
                        errors.accept("A mod failed while hearing about a creature", e);
                    }
                }
            });
        } catch (RuntimeException e) {
            // The change is saved; not telling the mods does not undo it.
            errors.accept("Could not tell mods about a creature", e);
        }
    }

    private static <T> Result<T> badName() {
        return Result.failure(Error.validation(
                "Individual.BadName",
                Text.key(
                        "helixcore.refusal.creature_bad_name",
                        "A name has 1 to 32 letters, digits, spaces, apostrophes, hyphens or full stops.")));
    }

    private static <T> Result<T> noRecord() {
        return Result.failure(Error.notFound(
                "Individual.Unknown", Text.key("helixcore.refusal.creature_unknown", "You have no such creature.")));
    }

    private static <T> Result<T> notSaved() {
        return Result.failure(Error.failure(
                "Individual.NotSaved",
                Text.key("helixcore.refusal.creature_not_saved", "That could not be saved, so nothing was done.")));
    }

    private static Result<Summon> notOwned(Summon summon, int owned) {
        if (owned == 0) {
            return Result.failure(Error.forbidden(
                    "Summon.NotOwned",
                    Text.key("helixcore.refusal.summon_none", "You own no {name}.")
                            .with("name", summon.name())));
        }
        return Result.failure(Error.forbidden(
                "Summon.NotOwned",
                Text.key("helixcore.refusal.summon_all_out", "All your {name} are already out.")
                        .with("name", summon.name())));
    }

    private static Result<Summon> cannotSpawn(String name) {
        return Result.failure(Error.conflict(
                "Summon.CannotSpawn",
                Text.key("helixcore.refusal.summon_cannot_spawn", "{name} could not be called here.")
                        .with("name", name)));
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
        return Result.failure(Error.notFound(
                "Summon.Unknown",
                Text.key("helixcore.refusal.summon_unknown", "There is no summon {id}.")
                        .with("id", String.valueOf(summonId))));
    }

    private void bind(String summonId) {
        Summon used = summons.get(summonId);
        if (used != null) {
            summoner.bind(used.id(), used.bond().leash(), used.bond().sharedDamage());
        }
    }
}
