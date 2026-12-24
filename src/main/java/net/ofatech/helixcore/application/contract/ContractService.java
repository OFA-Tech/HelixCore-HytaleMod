package net.ofatech.helixcore.application.contract;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ContractsApi;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Party;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.ports.ContractStore;

/**
 * Offers, signs and judges the contracts between groups.
 *
 * <p>It reads what it needs from the groups before it takes its own lock, so the two can never wait for each other.
 * What changes in between is seen at the next tick.
 */
public final class ContractService implements ContractsApi {

    private static final Set<String> TERMS =
            Set.of(Contract.NON_AGGRESSION, Contract.DELIVERY, Contract.HIRED_FIGHTERS);

    private static final long DAY = 86_400;

    /** How long an ended contract stays in the history. */
    private static final long KEPT_FOR = 90 * DAY;

    private final ContractStore store;
    private final GroupService groups;
    private final Clock clock;
    private final BiPredicate<PlayerId, PlayerId> duelling;
    private final Fights fights = new Fights();
    private final List<Consumer<Change>> listeners = new CopyOnWriteArrayList<>();
    private volatile ContractRules rules = ContractRules.DEFAULT;
    private volatile Executor announcer = Runnable::run;
    private volatile BiConsumer<String, Throwable> errors = (message, cause) -> {};
    private volatile SavedContracts saved;

    /**
     * The groups as they were a moment ago.
     *
     * @param loaded the sides of the contracts there are, by id
     * @param gone those that are certainly over; one in neither is damaged in the save
     */
    private record Known(Map<String, Group> loaded, Set<String> gone, List<Relation> wars) {

        Optional<Relation> war(String groupId, String otherGroupId) {
            return wars.stream()
                    .filter(war -> Set.of(war.first(), war.second()).equals(Set.of(groupId, otherGroupId)))
                    .findFirst();
        }
    }
    /**
     * @param duelling whether two players are in a duel with each other
     */
    public ContractService(
            ContractStore store, GroupService groups, Clock clock, BiPredicate<PlayerId, PlayerId> duelling) {
        this.store = store;
        this.groups = groups;
        this.clock = clock;
        this.duelling = duelling;
        this.saved = store.load();
    }

    public void rules(ContractRules next) {
        rules = next;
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
            return Result.failure(Error.notFound("Group.NotFound", "There is no such group."));
        }
        if (!TERMS.contains(offer.term())) {
            return Result.failure(Error.notFound("Contract.UnknownTerm", "There is no such kind of contract."));
        }
        if (!offer.owed().isEmpty()) {
            return Result.failure(
                    Error.validation("Contract.ItemsOff", "Contracts with items are switched off on this server."));
        }
        if (offer.term().equals(Contract.NON_AGGRESSION)
                && known().war(groupId, otherGroupId).isPresent()) {
            return Result.failure(atWar());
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
        synchronized (this) {
            return full(groupId) ? Result.failure(tooMany()) : change(Step.OFFERED, contract);
        }
    }

    @Override
    public Result<Contract> sign(PlayerId player, String groupId, String contractId) {
        return asMember(player, groupId, known -> sign(known, groupId, contractId));
    }

    private Result<Contract> sign(Known known, String groupId, String contractId) {
        Result<Contract> found = own(known, groupId, contractId, State.OFFERED);
        if (!found.isSuccess()) {
            return found;
        }
        Contract contract = found.value();
        Side side = contract.sideOf(groupId).orElseThrow();
        if (contract.parties().get(side).signed()) {
            return found;
        }
        if (!contract.paidUp(side) || !contract.paidUp(side.other())) {
            return Result.failure(
                    Error.validation("Contract.NotPaidUp", "Both groups must hand in what they owe first."));
        }
        if (contract.offer().term().equals(Contract.NON_AGGRESSION)
                && known.war(groupId, contract.parties().get(side.other()).groupId())
                        .isPresent()) {
            return Result.failure(atWar());
        }
        // The offering group's own offer counts already.
        if (side != contract.offer().offeredBy() && full(groupId)) {
            return Result.failure(tooMany());
        }
        Contract next = contract.signedBy(side, now());
        return change(next.state() == State.SIGNED ? Step.SIGNED : Step.CHANGED, next);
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
        return change(Step.ENDED, contract.ended(State.CANCELLED, now(), name(contract, side) + did));
    }

    @Override
    public Result<Contract> cancel(PlayerId player, String groupId, String contractId) {
        return asMember(player, groupId, known -> cancel(known, groupId, contractId));
    }

    private Result<Contract> cancel(Known known, String groupId, String contractId) {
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
                ? change(Step.ENDED, next.ended(State.CANCELLED, now(), "Both groups cancelled it"))
                : change(Step.CHANGED, next);
    }

    @Override
    public synchronized Result<Contract> cancelByAdmin(String contractId) {
        Optional<Contract> contract = saved.find(contractId);
        if (contract.isEmpty()) {
            return Result.failure(notFound());
        }
        return contract.get().open()
                ? change(Step.ENDED, contract.get().ended(State.CANCELLED, now(), "An admin cancelled it"))
                : Result.failure(wrongState());
    }

    @Override
    public synchronized List<Contract> of(String groupId) {
        return all().stream()
                .filter(contract -> contract.sideOf(groupId).isPresent())
                .toList();
    }

    @Override
    public synchronized List<Contract> all() {
        return saved.contracts().reversed();
    }

    @Override
    public synchronized Optional<Contract> find(String contractId) {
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

    /** Hears of a player killing another: that breaks non-aggression, unless the victim started the fight. */
    public void killed(PlayerId killer, PlayerId victim) {
        long now = now();
        if (duelling.test(killer, victim)
                || fights.startedBy(killer.value(), victim.value(), now)
                        .filter(victim.value()::equals)
                        .isPresent()) {
            return;
        }
        Optional<Group> theirs = groups.of(victim);
        Optional<Group> ours = groups.of(killer);
        if (ours.isPresent() && theirs.isPresent()) {
            killed(ours.get(), theirs.get(), now);
        }
    }

    private synchronized void killed(Group ours, Group theirs, long now) {
        for (Contract contract : saved.contracts()) {
            Optional<Side> side = contract.sideOf(ours.id());
            if (contract.state() == State.SIGNED
                    && contract.offer().term().equals(Contract.NON_AGGRESSION)
                    && now < contract.endsAt()
                    && side.isPresent()
                    && contract.sideOf(theirs.id()).equals(side.map(Side::other))) {
                change(Step.ENDED, broken(contract, side.get(), now, "killing a member of " + theirs.name()));
            }
        }
    }

    /** Called every few seconds: ends what is over. What cannot be saved is tried again the next time. */
    public void tick() {
        fights.tidy(now());
        judge(known());
    }

    private synchronized void judge(Known known) {
        long now = now();
        SavedContracts next = saved;
        List<Change> news = new ArrayList<>();
        for (Contract contract : saved.contracts()) {
            // One that is over stays up to date while a side has items waiting, for the owner they may go to.
            if (!contract.open() && !waiting(saved, contract)) {
                continue;
            }
            Contract current = refreshed(known, contract);
            Contract judged = contract.open() ? judged(known, current, now) : current;
            if (judged != current) {
                news.add(new Change(Step.ENDED, judged));
            }
            if (!judged.equals(contract)) {
                next = next.with(judged);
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
                .filter(contract -> !old(all, contract, now))
                .toList());
        if (!next.equals(saved)) {
            commit(next, news);
        }
    }

    // The contract as it stands at that second: ended if something ended it, or the same object.
    private Contract judged(Known known, Contract contract, long now) {
        boolean signed = contract.state() == State.SIGNED;
        for (Side side : Side.values()) {
            if (known.gone().contains(contract.parties().get(side).groupId())) {
                return signed
                        ? broken(contract, side, now, "disbanding")
                        : contract.ended(State.CANCELLED, now, name(contract, side) + " disbanded");
            }
        }
        if (contract.parties().values().stream()
                .anyMatch(party -> !known.loaded().containsKey(party.groupId()))) {
            // Damaged in the save: it cannot act, so nothing is judged until someone repairs it.
            return contract;
        }
        if (!signed) {
            return now >= contract.offeredAt() + rules.offerDays() * DAY
                    ? contract.ended(State.EXPIRED, now, "Not both groups signed it in time")
                    : contract;
        }
        if (!contract.offer().term().equals(Contract.NON_AGGRESSION)) {
            return contract;
        }
        Optional<Relation> war = known.war(
                        contract.parties().get(Side.PAYER).groupId(),
                        contract.parties().get(Side.DOER).groupId())
                .filter(one -> one.since() < contract.endsAt());
        if (war.isPresent()) {
            Side by = contract.sideOf(war.get().by()).orElseThrow();
            return broken(contract, by, now, "declaring war on " + name(contract, by.other()));
        }
        return now >= contract.endsAt()
                ? contract.ended(State.FULFILLED, now, "Both groups kept the peace to the end")
                : contract;
    }

    // Keeps each group's latest name and owner, for when it is gone.
    private static Contract refreshed(Known known, Contract contract) {
        Contract next = contract;
        for (Side side : Side.values()) {
            Party party = contract.parties().get(side);
            Group group = known.loaded().get(party.groupId());
            if (group != null) {
                next = next.with(side, party(group, party.signed()));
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
        synchronized (this) {
            return does.apply(known);
        }
    }

    private Known known() {
        Map<String, Group> loaded = new HashMap<>();
        Set<String> gone = new HashSet<>();
        for (Contract contract : saved.contracts()) {
            for (Party party : contract.parties().values()) {
                groups.find(party.groupId()).ifPresent(group -> loaded.put(group.id(), group));
                if (groups.gone(party.groupId())) {
                    gone.add(party.groupId());
                }
            }
        }
        return new Known(loaded, gone, groups.wars());
    }

    // The group's contract, if it is in that state.
    private Result<Contract> own(Known known, String groupId, String contractId, State state) {
        Optional<Contract> contract = saved.find(contractId);
        if (contract.isEmpty()) {
            return Result.failure(notFound());
        }
        if (contract.get().sideOf(groupId).isEmpty()) {
            return Result.failure(Error.forbidden("Contract.NotYours", "Your group is not part of that contract."));
        }
        // It may be over since the last look, so an offer cannot be signed in between.
        Contract current = contract.get();
        return current.state() == state && judged(known, current, now()) == current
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

    SavedContracts saved() {
        return saved;
    }

    /** Changes several things in one write. Contracts that come out different are news. */
    synchronized Result<SavedContracts> update(Function<SavedContracts, Result<SavedContracts>> change) {
        Result<SavedContracts> next = change.apply(saved);
        if (!next.isSuccess() || next.value().equals(saved)) {
            return next;
        }
        List<Change> news = next.value().contracts().stream()
                .filter(contract -> !saved.contracts().contains(contract))
                .map(contract -> new Change(Step.CHANGED, contract))
                .toList();
        return commit(next.value(), news) ? next : Result.failure(notSaved());
    }

    private Result<Contract> change(Step step, Contract contract) {
        return commit(saved.with(contract), List.of(new Change(step, contract)))
                ? Result.success(contract)
                : Result.failure(notSaved());
    }

    // Nothing counts before it is on disk.
    private boolean commit(SavedContracts next, List<Change> news) {
        if (!store.save(next)) {
            return false;
        }
        saved = next;
        for (Change change : news) {
            try {
                announcer.execute(() -> hear(change));
            } catch (RejectedExecutionException e) {
                // The server is stopping: nobody is left to tell.
                break;
            }
        }
        return true;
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

    private static Contract broken(Contract contract, Side by, long now, String how) {
        return contract.ended(State.BROKEN, now, name(contract, by) + " broke it by " + how);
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
        return Error.notFound("Contract.NotFound", "There is no such contract.");
    }

    static Error wrongState() {
        return Error.validation("Contract.WrongState", "That is not possible with this contract any more.");
    }

    private static Error notSaved() {
        return Error.failure("Contract.NotSaved", "The server cannot save contracts right now, so nothing changed.");
    }

    private static Error atWar() {
        return Error.validation("Contract.AtWar", "The groups are at war. They need peace first.");
    }

    private static Error tooMany() {
        return Error.validation("Contract.TooMany", "Your group has too many open contracts.");
    }
}
