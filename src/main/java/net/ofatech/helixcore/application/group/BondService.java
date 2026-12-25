package net.ofatech.helixcore.application.group;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.BondsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.BackgroundWriter;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.ports.BondStore;

/** The bonds between players: making them, ending them, and what they give as they grow old. */
public final class BondService implements BondsApi {

    private static final long OFFER_SECONDS = 60;

    private record Offer(PlayerId from, String kind, long until) {}

    private final Entries<Bond.Kind> kinds;
    // Every use is inside synchronized (this).
    private final List<Bond> bonds = new ArrayList<>();
    private final Map<PlayerId, Offer> offers = new HashMap<>();
    private final BondStore store;
    private final BackgroundWriter<List<Bond>> writer;
    private final PowersApi powers;
    private final BiPredicate<PlayerId, PlayerId> near;
    private final BiConsumer<PlayerId, String> signal;
    private final NeedService.Warnings notices;
    private final Clock clock;
    // "player|kind|other" of what is being given now, so powers are set on a change and not every second.
    private final Map<String, Integer> giving = new ConcurrentHashMap<>();

    /**
     * @param store keeps the bonds between runs
     * @param powers carries what a bond gives
     * @param near tells whether the second player is in the game and within the radius asked of the first;
     *     see {@link #within}
     * @param signal fires the signals of bonds
     * @param notices tells the two what happened
     * @param clock the time
     */
    public BondService(
            Tables tables,
            BondStore store,
            PowersApi powers,
            BiPredicate<PlayerId, PlayerId> near,
            BiConsumer<PlayerId, String> signal,
            NeedService.Warnings notices,
            Clock clock) {
        kinds = new Entries<>(tables, "bonds", "Kinds of bond");
        this.store = store;
        this.powers = powers;
        this.near = near;
        this.signal = signal;
        this.notices = notices;
        this.clock = clock;
        bonds.addAll(store.load());
        writer = new BackgroundWriter<>("bonds", store::save, () -> true, list -> Set.of(), List.of());
    }

    /**
     * Until this is called, a save writes at once.
     *
     * @param thread where the bonds are written
     * @param retry how long a write that failed waits for the next try
     */
    public void writeOn(Executor thread, Duration retry) {
        writer.on(thread, retry);
    }

    /** @return whether everything was written within the limit */
    public boolean flush(Duration limit) {
        return writer.flush(limit);
    }

    @Override
    public Subscription register(String modId, int priority, Bond.Kind kind) {
        return kinds.put(modId, priority, kind.id(), kind);
    }

    public List<Bond.Kind> kinds() {
        return new ArrayList<>(kinds.values());
    }

    @Override
    public Result<Bond.Kind> offer(PlayerId from, PlayerId to, String kindId) {
        List<Runnable> after = new ArrayList<>();
        Result<Bond.Kind> result;
        synchronized (this) {
            result = offerLocked(from, to, kindId, after);
        }
        Later.all(after);
        return result;
    }

    private Result<Bond.Kind> offerLocked(PlayerId from, PlayerId to, String kindId, List<Runnable> after) {
        Bond.Kind kind = kindId == null ? null : kinds.get(kindId);
        if (kind == null) {
            return Result.failure(Error.notFound(
                    "Bonds.Unknown",
                    Text.key("helixcore.refusal.bonds_unknown", "There is no bond {bond}.")
                            .with("bond", kindId)));
        }
        if (from.equals(to)) {
            return Result.failure(
                    Error.conflict("Bonds.Self", Text.key("helixcore.refusal.bonds_self", "A bond takes two.")));
        }
        if (find(from, to, kindId).isPresent()) {
            return Result.failure(Error.conflict(
                    "Bonds.Already", Text.key("helixcore.refusal.bonds_already", "You two already share that bond.")));
        }
        if (count(from, kindId) >= kind.most() || count(to, kindId) >= kind.most()) {
            return Result.failure(Error.conflict(
                    "Bonds.Full",
                    Text.key("helixcore.refusal.bonds_full", "One of you has as many bonds of {kind} as can be.")
                            .with("kind", kind.name())));
        }
        offers.put(to, new Offer(from, kindId, now() + OFFER_SECONDS));
        after.add(() -> notices.post(
                to,
                kind.name(),
                Refusals.said(
                        to,
                        Text.key(
                                "helixcore.answer.bond_offer",
                                "You are offered this bond. To take it: Actions tab, Bond, Bond accept."))));
        return Result.success(kind);
    }

    @Override
    public Result<Bond> accept(PlayerId player) {
        List<Runnable> after = new ArrayList<>();
        Result<Bond> result;
        synchronized (this) {
            result = acceptLocked(player, after);
        }
        Later.all(after);
        return result;
    }

    private Result<Bond> acceptLocked(PlayerId player, List<Runnable> after) {
        Offer offer = offers.remove(player);
        Bond.Kind kind = offer == null ? null : kinds.get(offer.kind());
        if (kind == null
                || offer.until() < now()
                || find(offer.from(), player, offer.kind()).isPresent()
                || count(offer.from(), offer.kind()) >= kind.most()
                || count(player, offer.kind()) >= kind.most()) {
            return Result.failure(Error.notFound(
                    "Bonds.NoOffer",
                    Text.key("helixcore.refusal.bonds_no_offer", "Nobody is waiting on your answer.")));
        }
        Bond bond = new Bond(offer.kind(), offer.from().value(), player.value(), now(), -1);
        bonds.add(bond);
        writer.save(List.copyOf(bonds));
        for (PlayerId each : List.of(offer.from(), player)) {
            after.add(() -> notices.post(
                    each,
                    kind.name(),
                    Refusals.said(each, Text.key("helixcore.command.bond_made", "The bond is made."))));
            after.add(() -> signal.accept(each, "bond:" + kind.id()));
        }
        return Result.success(bond);
    }

    @Override
    public boolean end(PlayerId player, PlayerId other, String kindId) {
        List<Runnable> after = new ArrayList<>();
        boolean result;
        synchronized (this) {
            result = endLocked(player, other, kindId, after);
        }
        Later.all(after);
        return result;
    }

    private boolean endLocked(PlayerId player, PlayerId other, String kindId, List<Runnable> after) {
        Optional<Bond> bond = find(player, other, kindId);
        if (bond.isEmpty()) {
            return false;
        }
        bonds.remove(bond.get());
        writer.save(List.copyOf(bonds));
        Bond.Kind kind = kinds.get(kindId);
        // First the powers of both, so nothing said to one of them can leave the other with theirs.
        for (PlayerId each : List.of(player, other)) {
            PlayerId partner = each.equals(player) ? other : player;
            if (giving.remove(key(each, kindId, partner)) != null) {
                after.add(() -> give(each, kindId, partner));
            }
        }
        for (PlayerId each : List.of(player, other)) {
            after.add(() -> notices.post(
                    each,
                    kind == null ? kindId : kind.name(),
                    Refusals.said(each, Text.key("helixcore.command.bond_broken", "The bond is broken."))));
            after.add(() -> signal.accept(each, "bond-broken:" + kindId));
        }
        return true;
    }

    @Override
    public synchronized List<Bond> of(PlayerId player) {
        return bonds.stream().filter(bond -> bond.of(player.value())).toList();
    }

    @Override
    public synchronized long age(PlayerId player, PlayerId other, String kindId) {
        return find(player, other, kindId).map(bond -> bond.ageDays(now())).orElse(-1L);
    }

    /**
     * Makes a bond older or younger, for testing and for a rite that deepens one.
     *
     * @return whether there was one
     */
    public synchronized boolean grow(PlayerId player, PlayerId other, String kindId, long days) {
        Optional<Bond> bond = find(player, other, kindId);
        if (bond.isEmpty()) {
            return false;
        }
        bonds.set(bonds.indexOf(bond.get()), bond.get().aged(days));
        writer.save(List.copyOf(bonds));
        return true;
    }

    /**
     * Called every second for one online player: each of their bonds gives what its age gives while the other
     * is near, and a bond that reached a stage tells both once.
     */
    public void tick(PlayerId player) {
        for (Bond bond : of(player)) {
            Bond.Kind kind = kinds.get(bond.kind());
            if (kind == null) {
                continue;
            }
            PlayerId other = PlayerId.of(bond.other(player.value()));
            int stage = kind.stageAt(bond.ageDays(now()));
            if (stage > bond.reached()) {
                reach(bond, kind, stage);
            }
            // -1 stands for giving nothing: they are apart, or the bond is too young to give.
            int gives = stage >= 0 && within(kind, player, other) ? stage : -1;
            Integer before;
            synchronized (this) {
                // Asked again: the bond may have ended while the distance was asked, and would be given for good.
                if (find(player, other, kind.id()).isEmpty()) {
                    continue;
                }
                before = giving.put(key(player, kind.id(), other), gives);
            }
            if (before == null || before != gives) {
                give(player, kind.id(), other);
            }
        }
    }

    // Outside the lock: what the bond gives this player now, or nothing once it is broken.
    private void give(PlayerId player, String kindId, PlayerId other) {
        String key = key(player, kindId, other);
        Newest.give(() -> giving.getOrDefault(key, -1), stage -> {
            Bond.Kind kind = kinds.get(kindId);
            powers.set(
                    player,
                    source(kindId, other),
                    stage < 0 || kind == null
                            ? List.of()
                            : kind.stages().get(stage).gives());
        });
    }

    // Asked through the predicate so the game can say "in the game and within this kind's radius".
    private boolean within(Bond.Kind kind, PlayerId player, PlayerId other) {
        java.util.function.ToDoubleBiFunction<PlayerId, PlayerId> measure = apart;
        if (measure != null) {
            double blocks = measure.applyAsDouble(player, other);
            return !Double.isNaN(blocks) && (kind.radius() <= 0 || blocks <= kind.radius());
        }
        return near.test(player, other) || (kind.radius() <= 0 && near.test(other, other));
    }

    private volatile java.util.function.ToDoubleBiFunction<PlayerId, PlayerId> apart;

    /**
     * Measures with each kind's own radius, in place of the yes-or-no answer given at the start.
     *
     * @param apart how many blocks lie between two players: not a number if either is out of the game, and
     *     infinite if they are in different worlds
     */
    public void distance(java.util.function.ToDoubleBiFunction<PlayerId, PlayerId> apart) {
        this.apart = apart;
    }

    private void reach(Bond bond, Bond.Kind kind, int stage) {
        List<Runnable> after = new ArrayList<>();
        synchronized (this) {
            reachLocked(bond, kind, stage, after);
        }
        Later.all(after);
    }

    private void reachLocked(Bond bond, Bond.Kind kind, int stage, List<Runnable> after) {
        int at = bonds.indexOf(bond);
        if (at < 0 || bonds.get(at).reached() >= stage) {
            return;
        }
        bonds.set(at, bond.reaching(stage));
        writer.save(List.copyOf(bonds));
        Bond.Stage reached = kind.stages().get(stage);
        for (UUID each : List.of(bond.first(), bond.second())) {
            PlayerId one = PlayerId.of(each);
            if (!reached.notice().isEmpty()) {
                after.add(() -> notices.post(one, kind.name(), reached.notice()));
            }
            after.add(() -> signal.accept(one, "bond-stage:" + kind.id() + ":" + reached.name()));
        }
    }

    /** Drops what is kept in memory for a player who left; their bonds stay. */
    public synchronized void forget(PlayerId player) {
        offers.remove(player);
        giving.keySet().removeIf(key -> key.startsWith(player.value() + "|"));
    }

    private Optional<Bond> find(PlayerId a, PlayerId b, String kindId) {
        return bonds.stream()
                .filter(bond -> bond.kind().equals(kindId) && bond.between(a.value(), b.value()))
                .findFirst();
    }

    private long count(PlayerId player, String kindId) {
        return bonds.stream()
                .filter(bond -> bond.kind().equals(kindId) && bond.of(player.value()))
                .count();
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }

    private static String key(PlayerId player, String kindId, PlayerId other) {
        return player.value() + "|" + kindId + "|" + other.value();
    }

    private static String source(String kindId, PlayerId other) {
        return "bond:" + kindId + ":" + other.value();
    }
}
