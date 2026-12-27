package net.ofatech.helixcore.application.contract;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ContractsApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Ending;
import net.ofatech.helixcore.domain.model.contract.Contract.Owed;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Party;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.item.AccessorySlot;
import net.ofatech.helixcore.domain.ports.ContractStore;

/**
 * Offers, signs and judges the contracts between groups.
 *
 * <p>It reads what it needs from the groups before it takes its own lock, so the two can never wait for each other.
 * What changes in between is seen at the next tick.
 */
public final class ContractService implements ContractsApi {

    /** The terms this service judges by itself. */
    private static final List<Term> BUILT_IN = List.of(
            new Term(
                    Contract.NON_AGGRESSION,
                    "Non-aggression",
                    "Neither group kills members of the other or declares war on it."),
            new Term(Contract.DELIVERY, "Delivery", "One group hands in goods and gets a payment for them."),
            new Term(
                    Contract.HIRED_FIGHTERS,
                    "Hired fighters",
                    "One group is paid to defeat members of a third group. The same player counts once a day."));

    private static final long DAY = 86_400;

    /** How many offers one group may have open to the same other group, so nobody is buried in them. */
    private static final int OFFERS_TO_ONE = 3;

    /** How long an ended contract stays in the history. */
    private static final long KEPT_FOR = 90 * DAY;

    private final Entries<Registered> terms;
    private final ContractStore store;
    private final GroupService groups;
    private final Clock clock;
    private final BiPredicate<PlayerId, PlayerId> duelling;
    private final Fights fights = new Fights();
    /** Kills not counted yet, the oldest first; lost at a restart. */
    private final BlockingQueue<Kill> kills = new LinkedBlockingQueue<>(MAX_WAITING);

    // Kills that could not be saved yet; far more than a server makes while its disk fails for an hour.
    static final int MAX_WAITING = 10_000;

    private final AtomicBoolean counting = new AtomicBoolean();
    private final AtomicBoolean full = new AtomicBoolean();
    private final Set<String> failed = ConcurrentHashMap.newKeySet();
    private volatile Executor counter = Runnable::run;
    /** What a write under way is about to save; set before it, cleared after {@link #saved} holds it. */
    private volatile SavedContracts writing;

    private final List<Consumer<Change>> listeners = new CopyOnWriteArrayList<>();
    private volatile ContractRules rules = ContractRules.DEFAULT;
    private volatile Executor announcer = Runnable::run;
    private volatile BiConsumer<String, Throwable> errors = (message, cause) -> {};
    private volatile ItemTransfers transfers;
    private volatile SavedContracts saved;

    /**
     * The groups as they were a moment ago.
     *
     * @param loaded the groups the contracts name, by id
     * @param gone those that are certainly over; one in neither is damaged in the save
     * @param owners who led those that ended since the start
     */
    private record Registered(String modId, Term term) {}

    private record Known(
            Map<String, Group> loaded,
            Set<String> gone,
            Map<String, UUID> owners,
            List<Relation> wars,
            Map<String, String> sides) {

        // Whose side a group the contracts name is on.
        String side(String groupId) {
            return sides.getOrDefault(groupId, groupId);
        }

        Optional<Relation> war(String groupId, String otherGroupId) {
            String one = side(groupId);
            String two = side(otherGroupId);
            return wars.stream()
                    .filter(war -> !one.equals(two) && war.has(one) && war.has(two))
                    .findFirst();
        }
    }

    /** A kill that may matter to a contract, as it was when it happened. */
    private record Kill(String ours, String theirs, String theirName, UUID victim, boolean provoked, long at) {}

    /** How a contract is over, and the line about it in its history. */
    private record End(Ending ending, String text) {}

    /**
     * @param duelling whether two players are in a duel with each other
     */
    public ContractService(
            Tables tables,
            ContractStore store,
            GroupService groups,
            Clock clock,
            BiPredicate<PlayerId, PlayerId> duelling) {
        terms = new Entries<>(tables, "contract-terms", "Kinds of contract");
        BUILT_IN.forEach(term -> register("helixcore", Entries.BUILT_IN, term));
        this.store = store;
        this.groups = groups;
        this.clock = clock;
        this.duelling = duelling;
        this.saved = store.load();
    }

    // A faction's war may not break the deal of a member group that did not decide it. Reads without this lock:
    // the group service asks under its own.
    public Optional<Error> warBarred(String groupId, String otherGroupId) {
        Set<String> ours = idsOf(groups.sideId(groupId));
        if (ours.size() > 1 && store.unread(ours, idsOf(groups.sideId(otherGroupId)))) {
            return Optional.of(unreadContracts());
        }
        ours.remove(groupId);
        Set<String> theirs = idsOf(groups.sideId(otherGroupId));
        boolean bound = standing()
                .filter(contract -> contract.state() == State.SIGNED
                        && contract.offer().term().equals(Contract.NON_AGGRESSION))
                .map(ContractService::groupsOf)
                .anyMatch(ids ->
                        ids.stream().anyMatch(ours::contains) && ids.stream().anyMatch(theirs::contains));
        return bound
                ? Optional.of(Error.conflict(
                        "Faction.NonAggression",
                        Text.key(
                                "helixcore.refusal.faction_non_aggression",
                                "A group of your faction has a non-aggression contract with them.")))
                : Optional.empty();
    }

    private Set<String> idsOf(String side) {
        return groups.groupsOf(side).stream().map(Group::id).collect(Collectors.toSet());
    }

    // Hired fighters need their two groups and their target on different sides.
    public Optional<Error> joinBarred(List<Set<String>> parts) {
        if (store.unread(parts.get(0), parts.get(1))) {
            return Optional.of(unreadContracts());
        }
        boolean meet = standing()
                .filter(contract -> contract.open() && contract.offer().term().equals(Contract.HIRED_FIGHTERS))
                .map(ContractService::groupsOf)
                .anyMatch(ids -> ids.stream().anyMatch(parts.get(0)::contains)
                        && ids.stream().anyMatch(parts.get(1)::contains));
        return meet
                ? Optional.of(Error.conflict(
                        "Faction.HiredFighters",
                        Text.key(
                                "helixcore.refusal.faction_hired_fighters",
                                "A contract for hired fighters stands between these groups; it must end first.")))
                : Optional.empty();
    }

    public void rules(ContractRules next) {
        rules = next;
    }

    /** Where kills are counted and saved; until this is called, on the thread that reports them. */
    public void countsOn(Executor executor) {
        counter = executor;
    }

    /** The part that moves items; it needs this service first. */
    public void movesWith(ItemTransfers next) {
        transfers = next;
    }

    /**
     * @param executor where listeners are told, one after the other
     * @param problems receives a listener that failed
     */
    public void announce(Executor executor, BiConsumer<String, Throwable> problems) {
        announcer = executor;
        errors = problems;
    }

    /**
     * @return whether changes are being kept; while they are not, every change is refused
     */
    public boolean kept() {
        return store.kept();
    }

    @Override
    public Result<Contract> offer(PlayerId player, String groupId, String otherGroupId, Contract.Offer offer) {
        Result<Group> ours = groups.allowed(player, groupId, Group.Permission.CONTRACTS);
        if (!ours.isSuccess()) {
            return Result.failure(ours.error());
        }
        Optional<Group> theirs = groups.find(otherGroupId);
        if (theirs.isEmpty()) {
            return Result.failure(Error.notFound(
                    "Group.NotFound", Text.key("helixcore.refusal.group_not_found", "There is no such group.")));
        }
        if (!terms.containsKey(offer.term())) {
            return Result.failure(unknownTerm());
        }
        if (offer.term().equals(Contract.HIRED_FIGHTERS)
                && groups.find(offer.targetGroupId()).isEmpty()) {
            return Result.failure(Error.notFound(
                    "Group.NotFound",
                    Text.key("helixcore.refusal.group_not_found_to_fight", "There is no such group to fight.")));
        }
        if (!offer.owed().isEmpty() && !rules.items()) {
            return Result.failure(itemsOff());
        }
        long now = now();
        Contract contract;
        try {
            contract = new Contract(
                    UUID.randomUUID().toString(),
                    offer,
                    Map.of(
                            offer.offeredBy(), party(ours.value(), false),
                            offer.offeredBy().other(), party(theirs.get(), false)),
                    State.OFFERED,
                    now,
                    0,
                    List.of(),
                    0,
                    Map.of(),
                    Set.of(),
                    List.of(new Contract.Entry(now, ours.value().name() + " offered it")));
        } catch (DomainException e) {
            return Result.failure(Error.validation("Contract.BadOffer", e.getMessage()));
        }
        return locked(() -> {
            if (full(groupId)) {
                return Result.failure(tooMany());
            }
            long toThem = saved.contracts().stream()
                    .filter(one -> one.state() == State.OFFERED
                            && one.sideOf(groupId)
                                    .filter(one.offer().offeredBy()::equals)
                                    .isPresent()
                            && one.sideOf(otherGroupId).isPresent())
                    .count();
            return toThem >= OFFERS_TO_ONE
                    ? Result.failure(Error.validation(
                            "Contract.TooManyToThem",
                            Text.key(
                                            "helixcore.refusal.contract_too_many_to_them",
                                            "Your group has {number} open offers to that group already. Take one back first.")
                                    .with("number", OFFERS_TO_ONE)))
                    : markedAndSaved(player, Step.OFFERED, () -> contract, groupId, otherGroupId);
        });
    }

    @Override
    public Result<Contract> sign(PlayerId player, String groupId, String contractId) {
        Optional<Error> damaged = find(contractId)
                .flatMap(contract -> groups.damaged(groupsOf(contract).toArray(String[]::new)));
        return damaged.isPresent()
                ? Result.failure(damaged.get())
                : asMember(player, groupId, known -> sign(known, player, groupId, contractId));
    }

    private Result<Contract> sign(Known known, PlayerId player, String groupId, String contractId) {
        Result<Contract> found = own(known, groupId, contractId, State.OFFERED);
        if (!found.isSuccess()) {
            return found;
        }
        Contract contract = found.value();
        Side side = contract.sideOf(groupId).orElseThrow();
        if (contract.parties().get(side).signed()) {
            return found;
        }
        if (!contract.offer().owed().isEmpty() && !rules.items()) {
            return Result.failure(itemsOff());
        }
        if (!contract.paidUp(side) || !contract.paidUp(side.other())) {
            return Result.failure(Error.validation(
                    "Contract.NotPaidUp",
                    Text.key(
                            "helixcore.refusal.contract_not_paid_up",
                            "Both groups must hand in what they owe first.")));
        }
        // The offering group's own offer counts already.
        if (side != contract.offer().offeredBy() && full(groupId)) {
            return Result.failure(tooMany());
        }
        return markedAndSaved(
                player,
                contract.signedBy(side, now()).state() == State.SIGNED ? Step.SIGNED : Step.CHANGED,
                // Timed where the mark is set: from then on a kill counts.
                () -> contract.signedBy(side, now()),
                groupId,
                contract.parties().get(side.other()).groupId());
    }

    @Override
    public Result<Contract> withdraw(PlayerId player, String groupId, String contractId) {
        return asMember(player, groupId, known -> withdraw(known, groupId, contractId));
    }

    private Result<Contract> withdraw(Known known, String groupId, String contractId) {
        Result<Contract> found = own(known, groupId, contractId, State.OFFERED);
        if (!found.isSuccess()) {
            return found;
        }
        Contract contract = found.value();
        Side side = contract.sideOf(groupId).orElseThrow();
        String did = side == contract.offer().offeredBy() ? " took it back" : " turned it down";
        return end(contract, Ending.CANCELLED, name(contract, side) + did);
    }

    @Override
    public Result<Contract> cancel(PlayerId player, String groupId, String contractId) {
        return asMember(player, groupId, known -> cancel(known, groupId, contractId));
    }

    private Result<Contract> cancel(Known known, String groupId, String contractId) {
        if (!countKills()) {
            return Result.failure(notSaved());
        }
        Result<Contract> found = own(known, groupId, contractId, State.SIGNED);
        if (!found.isSuccess()) {
            return found;
        }
        Contract contract = found.value();
        Side side = contract.sideOf(groupId).orElseThrow();
        if (contract.cancelAgreed().contains(side)) {
            return found;
        }
        Contract next = contract.cancelWantedBy(side, now());
        return next.cancelAgreed().contains(side.other())
                ? end(next, Ending.CANCELLED, "Both groups cancelled it")
                : change(Step.CHANGED, next);
    }

    @Override
    public CompletableFuture<Result<Contract>> handIn(PlayerId player, String groupId, String contractId) {
        if (!rules.items()) {
            return CompletableFuture.completedFuture(Result.failure(itemsOff()));
        }
        Result<Contract> found =
                asMember(player, groupId, known -> own(known, groupId, contractId, State.OFFERED, State.SIGNED));
        if (!found.isSuccess()) {
            return CompletableFuture.completedFuture(found);
        }
        Contract contract = found.value();
        Side side = contract.sideOf(groupId).orElseThrow();
        // Before the signing a side owes a payment or a deposit, never both; goods come after it.
        Optional<Owed> owed = contract.offer().owed().stream()
                .filter(one -> one.side() == side && (one.part() == Part.GOODS) == (contract.state() == State.SIGNED))
                .findFirst();
        if (owed.isEmpty()) {
            return CompletableFuture.completedFuture(Result.failure(Error.validation(
                    "Contract.NothingOwed",
                    Text.key(
                            "helixcore.refusal.contract_nothing_owed",
                            "Your group has nothing to hand in there right now."))));
        }
        return transfers.handIn(player, contractId, side, owed.get().part()).thenApply(moved -> {
            if (!moved.isSuccess()) {
                return Result.failure(moved.error());
            }
            // These may have been the last goods.
            judge(known());
            return find(contractId).map(Result::success).orElseGet(() -> Result.failure(notFound()));
        });
    }

    @Override
    public CompletableFuture<Result<Integer>> collect(PlayerId player, String groupId) {
        if (groupId.isBlank()) {
            return transfers
                    .collect(player, SavedContracts.ofPlayer(player.value()))
                    .thenApply(Result::success);
        }
        Result<Group> group = groups.allowed(player, groupId, Group.Permission.CONTRACTS);
        return group.isSuccess()
                ? transfers.collect(player, SavedContracts.ofGroup(groupId)).thenApply(Result::success)
                : CompletableFuture.completedFuture(Result.failure(group.error()));
    }

    @Override
    public Map<String, List<Contract.Held>> collections() {
        return saved.lists().stream()
                .collect(Collectors.groupingBy(
                        SavedContracts.Listed::owner,
                        Collectors.mapping(SavedContracts.Listed::stack, Collectors.toList())));
    }

    @Override
    public Result<Contract> cancelByAdmin(String contractId) {
        return locked(() -> cancelledByAdmin(contractId));
    }

    private Result<Contract> cancelledByAdmin(String contractId) {
        if (!countKills()) {
            return Result.failure(notSaved());
        }
        Optional<Contract> contract = saved.find(contractId);
        if (contract.isEmpty()) {
            return Result.failure(notFound());
        }
        return contract.get().open()
                ? end(contract.get(), Ending.CANCELLED, "An admin cancelled it")
                : Result.failure(wrongState());
    }

    @Override
    public List<UnfinishedMove> unfinishedMoves() {
        return transfers.unfinished();
    }

    @Override
    public Result<ItemMove> settle(long moveNumber, boolean moved, String by) {
        return transfers.settle(moveNumber, moved, by);
    }

    Result<UnfinishedMove> maySettle(long moveNumber, boolean moved) {
        return transfers.maySettle(moveNumber, moved);
    }

    @Override
    public Subscription register(String modId, int priority, Term term) {
        return terms.put(modId, priority, term.id(), new Registered(modId, term));
    }

    @Override
    public List<Term> terms() {
        return terms.values().stream().map(Registered::term).toList();
    }

    @Override
    public Result<Contract> fulfilled(String modId, String contractId) {
        return byMod(
                modId,
                contractId,
                contract ->
                        Result.success(new End(Ending.FULFILLED, name(contract, Side.DOER) + " did what was agreed")));
    }

    @Override
    public Result<Contract> broken(String modId, String contractId, String groupId) {
        return byMod(
                modId,
                contractId,
                contract -> contract.sideOf(groupId)
                        .map(side -> Result.success(broken(contract, side, "not doing what was agreed")))
                        .orElseGet(() -> Result.failure(notYours())));
    }

    // Ends a contract the way the mod that judges its term says.
    private Result<Contract> byMod(String modId, String contractId, Function<Contract, Result<End>> how) {
        Known known = known();
        return locked(() -> {
            Optional<Contract> found = saved.find(contractId);
            if (found.isEmpty()) {
                return Result.failure(notFound());
            }
            Contract contract = found.get();
            String term = contract.offer().term();
            if (BUILT_IN.stream().anyMatch(one -> one.id().equals(term))) {
                return Result.failure(Error.validation(
                        "Contract.BuiltIn",
                        Text.key(
                                "helixcore.refusal.contract_built_in",
                                "HelixCore judges that kind of contract itself.")));
            }
            if (!terms.containsKey(term)) {
                return Result.failure(unknownTerm());
            }
            if (!terms.get(term).modId().equals(modId)) {
                return Result.failure(Error.validation(
                        "Contract.NotYourTerm",
                        Text.key(
                                "helixcore.refusal.contract_not_your_term",
                                "Another mod judges that kind of contract.")));
            }
            if (contract.state() != State.SIGNED
                    || judged(known, contract, now()).isPresent()) {
                return Result.failure(wrongState());
            }
            Result<End> end = how.apply(contract);
            return end.isSuccess()
                    ? end(contract, end.value().ending(), end.value().text())
                    : Result.failure(end.error());
        });
    }

    @Override
    public List<Contract> of(String groupId) {
        return all().stream()
                .filter(contract -> contract.sideOf(groupId).isPresent())
                .toList();
    }

    @Override
    public List<Contract> all() {
        return saved.contracts().reversed();
    }

    @Override
    public Optional<Contract> find(String contractId) {
        return saved.find(contractId);
    }

    @Override
    public void onChange(Consumer<Change> listener) {
        listeners.add(listener);
    }

    /** Hears of every hit one player lands on another. It never waits for a save. */
    public void struck(PlayerId by, PlayerId hurt) {
        if (!duelling.test(by, hurt)) {
            fights.struck(by.value(), hurt.value(), now());
        }
    }

    /**
     * Hears of a player killing another. That breaks non-aggression, unless the victim started the fight, and counts
     * for hired fighters either way. A duel is neither. What the kill was is decided now; it is counted on the
     * thread that saves, and waits until it could be saved.
     */
    public void killed(PlayerId killer, PlayerId victim) {
        long now = now();
        if (duelling.test(killer, victim)) {
            return;
        }
        boolean provoked = fights.startedBy(killer.value(), victim.value(), now)
                .filter(victim.value()::equals)
                .isPresent();
        Optional<Group> theirs = groups.of(victim);
        Optional<Group> ours = groups.of(killer);
        if (ours.isEmpty() || theirs.isEmpty() || !underContract(ours.get().id())) {
            return;
        }
        Group other = theirs.get();
        if (!kills.offer(new Kill(ours.get().id(), other.id(), other.name(), victim.value(), provoked, now))) {
            if (full.compareAndSet(false, true)) {
                errors.accept(
                        "Already " + MAX_WAITING + " kills wait for contracts to be saved; more are not counted", null);
            }
            return;
        }
        startCounting();
    }

    // What is saved and what is being saved, without the lock: nobody who asks this waits for a write. The mark
    // is read first, so a contract that moves from one to the other in between is not missed.
    private Stream<Contract> standing() {
        SavedContracts next = writing;
        return Stream.of(next, saved).filter(Objects::nonNull).flatMap(all -> all.contracts().stream());
    }

    private boolean underContract(String groupId) {
        return standing()
                .anyMatch(contract -> contract.state() == State.SIGNED
                        && contract.sideOf(groupId).isPresent());
    }

    // One counting task at a time.
    private void startCounting() {
        if (!counting.compareAndSet(false, true)) {
            return;
        }
        counter.execute(() -> {
            boolean counted = false;
            try {
                counted = countKills();
            } finally {
                counting.set(false);
            }
            // One may have arrived after the last was taken.
            if (counted && !kills.isEmpty()) {
                startCounting();
            }
        });
    }

    // One contract that throws must not stop the others.
    private void failed(Contract contract, RuntimeException failure) {
        if (failed.add(contract.id())) {
            errors.accept("The contract " + contract.id() + " fails and is left as it is", failure);
        }
    }

    // Oldest first. Whatever else would end or change a signed contract calls this first and goes no further while
    // a kill still waits, so no contract ends as kept over a kill from before its end.
    private boolean countKills() {
        return locked(this::countWaiting);
    }

    private boolean countWaiting() {
        for (Kill kill = kills.peek(); kill != null; kill = kills.peek()) {
            if (!count(kill)) {
                return false;
            }
            kills.poll();
        }
        full.set(false);
        return true;
    }

    // Everything one kill does is one write, so it counts once or not yet.
    private boolean count(Kill kill) {
        SavedContracts next = saved;
        List<Change> news = new ArrayList<>();
        for (Contract contract : saved.contracts()) {
            try {
                Optional<Side> side = contract.sideOf(kill.ours());
                if (contract.state() != State.SIGNED
                        || kill.at() < contract.signedAt()
                        || kill.at() >= contract.endsAt()
                        || side.isEmpty()) {
                    continue;
                }
                String term = contract.offer().term();
                Contract after = contract;
                End end = null;
                if (term.equals(Contract.NON_AGGRESSION)
                        && !kill.provoked()
                        && contract.sideOf(kill.theirs()).equals(side.map(Side::other))) {
                    end = broken(contract, side.get(), "killing a member of " + kill.theirName());
                } else if (term.equals(Contract.HIRED_FIGHTERS)
                        && side.get() == Side.DOER
                        && contract.offer().targetGroupId().equals(kill.theirs())
                        && contract.counts(kill.victim(), kill.at())) {
                    after = contract.defeated(kill.victim(), kill.at());
                    if (after.progress() >= after.offer().goal()) {
                        end = new End(
                                Ending.FULFILLED,
                                name(after, Side.DOER) + " defeated enough members of " + kill.theirName());
                    }
                } else {
                    continue;
                }
                if (end == null) {
                    next = next.with(after);
                    news.add(new Change(Step.PROGRESS, after));
                } else {
                    next = next.ended(after, end.ending(), kill.at(), end.text());
                    news.add(new Change(Step.ENDED, next.find(after.id()).orElseThrow()));
                }
            } catch (RuntimeException e) {
                failed(contract, e);
            }
        }
        return next.equals(saved) || commit(next, news);
    }

    /** Called every few seconds: ends what is over. What cannot be saved is tried again the next time. */
    public void tick() {
        fights.tidy(now());
        // Read first: a group that ends after this may not be among what is judged.
        Set<String> ended = groups.ended();
        if (judge(known())) {
            groups.forgetOwners(ended);
            groups.cleanUpEndedLeaders();
        }
    }

    /** @return whether what was found out about the groups is now saved */
    private boolean judge(Known known) {
        return locked(() -> judged(known));
    }

    private boolean judged(Known known) {
        if (!countKills()) {
            return false;
        }
        long now = now();
        SavedContracts next = saved;
        List<Change> news = new ArrayList<>();
        for (Contract contract : saved.contracts()) {
            try {
                // One that is over stays up to date while a side has items waiting, for the owner they may go to.
                if (!contract.open() && !waiting(saved, contract)) {
                    continue;
                }
                Contract current = refreshed(known, contract);
                Optional<End> end = contract.open() ? judged(known, current, now) : Optional.empty();
                if (end.isPresent()) {
                    next = next.ended(
                            current, end.get().ending(), now, end.get().text());
                    news.add(new Change(Step.ENDED, next.find(contract.id()).orElseThrow()));
                } else if (!current.equals(contract)) {
                    next = next.with(current);
                }
            } catch (RuntimeException e) {
                failed(contract, e);
            }
        }
        for (Contract contract : next.contracts().reversed()) {
            for (Party party : contract.parties().values()) {
                if (known.gone().contains(party.groupId())) {
                    next = next.handedOver(
                            SavedContracts.ofGroup(party.groupId()), SavedContracts.ofPlayer(party.owner()));
                }
            }
        }
        SavedContracts all = next;
        next = next.withContracts(next.contracts().stream()
                .filter(contract -> {
                    try {
                        return !old(all, contract, now);
                    } catch (RuntimeException e) {
                        failed(contract, e);
                        return true;
                    }
                })
                .toList());
        return next.equals(saved) || commit(next, news);
    }

    // How the contract is over at that second; empty while it is not.
    private Optional<End> judged(Known known, Contract contract, long now) {
        boolean signed = contract.state() == State.SIGNED;
        for (Side side : Side.values()) {
            if (known.gone().contains(contract.parties().get(side).groupId())) {
                return Optional.of(
                        signed
                                ? new End(
                                        side == Side.PAYER ? Ending.PAYER_GONE : Ending.DOER_GONE,
                                        name(contract, side) + " broke it by disbanding")
                                : new End(Ending.CANCELLED, name(contract, side) + " disbanded"));
            }
        }
        if (contract.offer().term().equals(Contract.HIRED_FIGHTERS)
                && known.gone().contains(contract.offer().targetGroupId())) {
            return Optional.of(new End(Ending.CANCELLED, "The group to fight disbanded"));
        }
        if (!known.loaded().keySet().containsAll(groupsOf(contract))) {
            // Damaged in the save: it cannot act, so nothing is judged until someone repairs it.
            return Optional.empty();
        }
        if (!signed) {
            return now >= contract.offeredAt() + rules.offerDays() * DAY
                    ? Optional.of(new End(Ending.EXPIRED, "Not both groups signed it in time"))
                    : Optional.empty();
        }
        if (!contract.offer().term().equals(Contract.NON_AGGRESSION)) {
            return worked(contract, now);
        }
        Optional<Relation> war = known.war(
                        contract.parties().get(Side.PAYER).groupId(),
                        contract.parties().get(Side.DOER).groupId())
                .filter(one -> one.since() < contract.endsAt());
        if (war.isPresent()) {
            Side by = known.side(contract.parties().get(Side.PAYER).groupId())
                            .equals(war.get().by())
                    ? Side.PAYER
                    : Side.DOER;
            return Optional.of(broken(contract, by, "declaring war on " + name(contract, by.other())));
        }
        return now >= contract.endsAt()
                ? Optional.of(new End(Ending.FULFILLED, "Both groups kept the peace to the end"))
                : Optional.empty();
    }

    // A signed contract in which one side has something to do before the end date.
    private Optional<End> worked(Contract contract, long now) {
        boolean goodsMissing = contract.missing(Side.DOER, Part.GOODS) > 0;
        if (contract.offer().term().equals(Contract.DELIVERY) && !goodsMissing) {
            return Optional.of(new End(Ending.FULFILLED, name(contract, Side.DOER) + " delivered everything"));
        }
        // What was on its way before the end date still counts.
        if (now < contract.endsAt()
                || saved.moves().stream().anyMatch(move -> move.contractId().equals(contract.id()))) {
            return Optional.empty();
        }
        if (!terms.containsKey(contract.offer().term())) {
            return Optional.of(new End(Ending.CANCELLED, "The mod that judges it is not on this server any more"));
        }
        return Optional.of(
                goodsMissing && !rules.items()
                        ? new End(Ending.CANCELLED, "It ended while contracts with items were switched off")
                        : broken(contract, Side.DOER, "not finishing in time"));
    }

    // Keeps each group's latest name and owner, for when it is gone.
    private static Contract refreshed(Known known, Contract contract) {
        Contract next = contract;
        for (Side side : Side.values()) {
            Party party = contract.parties().get(side);
            Group group = known.loaded().get(party.groupId());
            if (group != null) {
                next = next.with(side, party(group, party.signed()));
            } else if (known.owners().containsKey(party.groupId())) {
                // It ended; a new lead may not have reached the contract yet.
                UUID owner = known.owners().get(party.groupId());
                next = next.with(side, new Party(party.groupId(), party.name(), owner, party.signed()));
            }
        }
        return next;
    }

    // Whether items of one of its sides wait to be collected or are on their way.
    private static boolean waiting(SavedContracts all, Contract contract) {
        return contract.parties().values().stream()
                .map(party -> SavedContracts.ofGroup(party.groupId()))
                .anyMatch(list -> !all.listOf(list).isEmpty()
                        || all.moves().stream().anyMatch(move -> move.owner().equals(list)));
    }

    private static boolean old(SavedContracts all, Contract contract, long now) {
        // One that still holds items is never forgotten.
        return !contract.open()
                && contract.held().isEmpty()
                && !waiting(all, contract)
                && now - contract.history().getLast().at() > KEPT_FOR;
    }

    // Does it for a group the player may act for, and otherwise says why not.
    private Result<Contract> asMember(PlayerId player, String groupId, Function<Known, Result<Contract>> does) {
        Result<Group> group = groups.allowed(player, groupId, Group.Permission.CONTRACTS);
        if (!group.isSuccess()) {
            return Result.failure(group.error());
        }
        Known known = known();
        return locked(() -> {
            // Asked again: the right may be gone by the time the lock is ours.
            Result<Group> still = groups.allowed(player, groupId, Group.Permission.CONTRACTS);
            return still.isSuccess() ? does.apply(known) : Result.failure(still.error());
        });
    }

    // Also tells the sides of groups no contract names yet.
    private Known known(String... asked) {
        Map<String, Group> loaded = new HashMap<>();
        Set<String> gone = new HashSet<>();
        Map<String, UUID> owners = new HashMap<>();
        Map<String, String> sides = new HashMap<>();
        for (String id : asked) {
            sides.put(id, groups.sideId(id));
        }
        for (Contract contract : saved.contracts()) {
            for (String id : groupsOf(contract)) {
                sides.put(id, groups.sideId(id));
                groups.find(id).ifPresent(group -> loaded.put(group.id(), group));
                if (groups.gone(id)) {
                    gone.add(id);
                    groups.lastOwner(id).ifPresent(owner -> owners.put(id, owner));
                }
            }
        }
        return new Known(loaded, gone, owners, groups.wars(), sides);
    }

    // Its sides, and the group that hired fighters are sent against.
    private static Set<String> groupsOf(Contract contract) {
        Set<String> ids = new HashSet<>();
        contract.parties().values().forEach(party -> ids.add(party.groupId()));
        if (contract.offer().term().equals(Contract.HIRED_FIGHTERS)) {
            ids.add(contract.offer().targetGroupId());
        }
        return ids;
    }

    // The group's contract, if it is in one of those states.
    private Result<Contract> own(Known known, String groupId, String contractId, State... states) {
        Optional<Contract> contract = saved.find(contractId);
        if (contract.isEmpty()) {
            return Result.failure(notFound());
        }
        if (contract.get().sideOf(groupId).isEmpty()) {
            return Result.failure(notYours());
        }
        // It may be over since the last look, so an offer cannot be signed in between.
        Contract current = contract.get();
        return List.of(states).contains(current.state())
                        && judged(known, current, now()).isEmpty()
                ? Result.success(current)
                : Result.failure(wrongState());
    }

    private boolean full(String groupId) {
        int most = rules.openAtOnce();
        return most > 0
                && saved.contracts().stream()
                                .filter(contract -> contract.sideOf(groupId)
                                        .filter(side -> contract.state() == State.SIGNED
                                                || contract.state() == State.OFFERED
                                                        && side
                                                                == contract.offer()
                                                                        .offeredBy())
                                        .isPresent())
                                .count()
                        >= most;
    }

    @Override
    public String setAside() {
        return store.setAside();
    }

    @Override
    public int damaged() {
        return store.damaged();
    }

    /** Whether nothing saved was left out: false for a protected, damaged or newer file, or a damaged entry. */
    public boolean readInFull() {
        return !store.unread() && store.damaged() == 0;
    }

    Result<Group> mayHandle(PlayerId player, String groupId) {
        return groups.allowed(player, groupId, Group.Permission.CONTRACTS);
    }

    SavedContracts saved() {
        return saved;
    }

    /**
     * What of a creature's recorded gear may give its body powers: an item being taken back gives nothing from the
     * moment the move is begun, as it may already be in the bag while the record still lists it.
     */
    public List<AccessorySlot.Stored> givingGear(UUID creature, List<AccessorySlot.Stored> recorded) {
        List<AccessorySlot.Stored> giving = new ArrayList<>(recorded);
        saved.moves().stream()
                .filter(move -> creature.equals(move.creature()) && move.way() == ItemMove.Way.OUT)
                .forEach(move -> giving.remove(move.item()));
        return giving;
    }

    /** Whether a gear move to or from this creature is open; read without this service's lock. */
    public boolean gearMoveIsOpen(UUID creature) {
        return saved.moves().stream()
                .anyMatch(move -> move.creature() != null && move.creature().equals(creature));
    }

    /** The moves that are not finished; exposed so other modules can inspect open gear moves. */
    public List<ItemMove> moves() {
        return saved.moves();
    }

    ContractRules rules() {
        return rules;
    }

    /** Changes several things in one write. Contracts that come out different are news. */
    Result<SavedContracts> update(Function<SavedContracts, Result<SavedContracts>> change) {
        return locked(() -> updated(change));
    }

    private Result<SavedContracts> updated(Function<SavedContracts, Result<SavedContracts>> change) {
        Result<SavedContracts> next = change.apply(saved);
        if (!next.isSuccess() || next.value().equals(saved)) {
            return next;
        }
        List<Change> news = next.value().contracts().stream()
                .filter(contract -> !saved.contracts().contains(contract))
                .map(contract -> new Change(contract.state() == State.SIGNED ? Step.PROGRESS : Step.CHANGED, contract))
                .toList();
        return commit(next.value(), news) ? next : Result.failure(notSaved());
    }

    // LOCK ORDER: this service's lock first, then the groups'. The groups' lock is held only inside, to check and
    // to mark, never around a write: a kill asks the groups and must not wait for one. So nothing that holds the
    // groups' lock may come here; a mod that tries from a group event is stopped instead of deadlocking.
    private <T> T locked(Supplier<T> does) {
        if (Thread.holdsLock(groups)) {
            throw new IllegalStateException("Contracts cannot be changed while the group lock is held");
        }
        try (var _ = Later.hold()) {
            synchronized (this) {
                return does.get();
            }
        }
    }

    // Under this lock. Sides, wars and damaged factions are asked and the contract marked in one stretch, so none
    // of them changes in between; the write comes after.
    private Result<Contract> markedAndSaved(
            PlayerId player, Step step, Supplier<Contract> made, String groupId, String otherGroupId) {
        Contract contract;
        List<Change> news;
        SavedContracts next;
        synchronized (groups) {
            Result<Group> still = groups.allowed(player, groupId, Group.Permission.CONTRACTS);
            if (!still.isSuccess()) {
                return Result.failure(still.error());
            }
            contract = made.get();
            Optional<Error> forbidden = forbidden(contract.offer(), groupId, otherGroupId);
            if (forbidden.isPresent()) {
                return Result.failure(forbidden.get());
            }
            // Built before the mark, so that only the write stands between it and the finally that clears it.
            news = List.of(new Change(step, contract));
            next = saved.with(contract);
            writing = next;
        }
        return commit(next, news) ? Result.success(contract) : Result.failure(notSaved());
    }

    private Optional<Error> forbidden(Contract.Offer offer, String groupId, String otherGroupId) {
        Optional<Error> damaged = groups.damaged(groupId, otherGroupId, offer.targetGroupId());
        if (damaged.isPresent()) {
            return damaged;
        }
        String ours = groups.sideId(groupId);
        String theirs = groups.sideId(otherGroupId);
        if (offer.term().equals(Contract.HIRED_FIGHTERS)
                && Stream.of(ours, theirs, groups.sideId(offer.targetGroupId()))
                                .distinct()
                                .count()
                        < 3) {
            return Optional.of(Error.validation(
                    "Contract.SameFaction",
                    Text.key(
                            "helixcore.refusal.contract_same_faction",
                            "Hired fighters cannot be hired within one faction.")));
        }
        boolean atWar = offer.term().equals(Contract.NON_AGGRESSION)
                && !ours.equals(theirs)
                && groups.wars().stream().anyMatch(war -> war.has(ours) && war.has(theirs));
        return atWar ? Optional.of(atWar()) : Optional.empty();
    }

    private Result<Contract> change(Step step, Contract contract) {
        return commit(saved.with(contract), List.of(new Change(step, contract)))
                ? Result.success(contract)
                : Result.failure(notSaved());
    }

    // Ends it and puts what it held in the right lists, in one write.
    private Result<Contract> end(Contract contract, Ending ending, String text) {
        SavedContracts next = saved.ended(contract, ending, now(), text);
        Contract ended = next.find(contract.id()).orElseThrow();
        return commit(next, List.of(new Change(Step.ENDED, ended)))
                ? Result.success(ended)
                : Result.failure(notSaved());
    }

    // Nothing counts before it is on disk.
    private boolean commit(SavedContracts next, List<Change> news) {
        try {
            if (!store.save(next)) {
                return false;
            }
            saved = next;
        } finally {
            writing = null;
        }
        Later.run(() -> announce(news));
        return true;
    }

    private void announce(List<Change> news) {
        for (Change change : news) {
            try {
                announcer.execute(() -> hear(change));
            } catch (RejectedExecutionException e) {
                // The server is stopping: nobody is left to tell.
                break;
            }
        }
    }

    private void hear(Change change) {
        for (Consumer<Change> listener : listeners) {
            try {
                listener.accept(change);
            } catch (RuntimeException | LinkageError e) {
                errors.accept("A listener for contracts failed", e);
            }
        }
    }

    private static End broken(Contract contract, Side by, String how) {
        return new End(
                by == Side.PAYER ? Ending.PAYER_BROKE : Ending.DOER_BROKE, name(contract, by) + " broke it by " + how);
    }

    private static Party party(Group group, boolean signed) {
        return new Party(group.id(), group.name(), group.owner(), signed);
    }

    private static String name(Contract contract, Side side) {
        return contract.parties().get(side).name();
    }

    long now() {
        return clock.instant().getEpochSecond();
    }

    private static Error notFound() {
        return Error.notFound(
                "Contract.NotFound", Text.key("helixcore.refusal.contract_not_found", "There is no such contract."));
    }

    private static Error notYours() {
        return Error.forbidden(
                "Contract.NotYours",
                Text.key("helixcore.refusal.contract_not_yours", "That group is not part of that contract."));
    }

    private static Error unknownTerm() {
        return Error.notFound(
                "Contract.UnknownTerm",
                Text.key("helixcore.refusal.contract_unknown_term", "There is no such kind of contract."));
    }

    static Error wrongState() {
        return Error.validation(
                "Contract.WrongState",
                Text.key(
                        "helixcore.refusal.contract_wrong_state", "That is not possible with this contract any more."));
    }

    private static Error notSaved() {
        return Error.failure(
                "Contract.NotSaved",
                Text.key(
                        "helixcore.refusal.contract_not_saved",
                        "The server cannot save contracts right now, so nothing changed."));
    }

    private static Error itemsOff() {
        return Error.validation(
                "Contract.ItemsOff",
                Text.key(
                        "helixcore.refusal.contract_items_off",
                        "Contracts with items are switched off on this server."));
    }

    private static Error atWar() {
        return Error.validation(
                "Contract.AtWar",
                Text.key("helixcore.refusal.contract_at_war", "The groups are at war. They need peace first."));
    }

    private static Error unreadContracts() {
        return Error.conflict(
                "Faction.ContractsUnread",
                Text.key(
                        "helixcore.refusal.faction_contracts_unread",
                        "The server could not read all of its contracts, so a faction cannot do this now. Tell an admin."));
    }

    private static Error tooMany() {
        return Error.validation(
                "Contract.TooMany",
                Text.key("helixcore.refusal.contract_too_many", "Your group has too many open contracts."));
    }
}
