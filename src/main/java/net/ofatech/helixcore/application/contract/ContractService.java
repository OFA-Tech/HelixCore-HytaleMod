package net.ofatech.helixcore.application.contract;

import java.time.Clock;
import java.util.ArrayList;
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
 * <p>It asks the groups while it holds its own lock, so the groups must never call it while they hold theirs.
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
    private SavedContracts saved;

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
    public synchronized Result<Contract> offer(
            PlayerId player, String groupId, String otherGroupId, Contract.Offer offer) {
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
                && war(groupId, otherGroupId).isPresent()) {
            return Result.failure(atWar());
        }
        if (full(groupId)) {
            return Result.failure(tooMany());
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
        return change(Step.OFFERED, contract);
    }

    @Override
    public synchronized Result<Contract> sign(PlayerId player, String groupId, String contractId) {
        Result<Contract> found = own(player, groupId, contractId, State.OFFERED);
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
                && war(groupId, contract.parties().get(side.other()).groupId()).isPresent()) {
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
    public synchronized Result<Contract> withdraw(PlayerId player, String groupId, String contractId) {
        Result<Contract> found = own(player, groupId, contractId, State.OFFERED);
        if (!found.isSuccess()) {
            return found;
        }
        Contract contract = found.value();
        Side side = contract.sideOf(groupId).orElseThrow();
        String did = side == contract.offer().offeredBy() ? " took it back" : " turned it down";
        return change(Step.ENDED, contract.ended(State.CANCELLED, now(), name(contract, side) + did));
    }

    @Override
    public synchronized Result<Contract> cancel(PlayerId player, String groupId, String contractId) {
        Result<Contract> found = own(player, groupId, contractId, State.SIGNED);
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
    public synchronized void killed(PlayerId killer, PlayerId victim) {
        long now = now();
        if (duelling.test(killer, victim)
                || fights.startedBy(killer.value(), victim.value(), now)
                        .filter(victim.value()::equals)
                        .isPresent()) {
            return;
        }
        Optional<Group> theirs = groups.of(victim);
        Optional<Group> ours = groups.of(killer);
        if (ours.isEmpty() || theirs.isEmpty()) {
            return;
        }
        for (Contract contract : saved.contracts()) {
            Optional<Side> side = contract.sideOf(ours.get().id());
            if (contract.state() == State.SIGNED
                    && contract.offer().term().equals(Contract.NON_AGGRESSION)
                    && now < contract.endsAt()
                    && side.isPresent()
                    && contract.sideOf(theirs.get().id()).equals(side.map(Side::other))) {
                change(
                        Step.ENDED,
                        broken(
                                contract,
                                side.get(),
                                now,
                                "killing a member of " + theirs.get().name()));
            }
        }
    }

    /** Called every few seconds: ends what is over. What cannot be saved is tried again the next time. */
    public synchronized void tick() {
        long now = now();
        fights.tidy(now);
        SavedContracts next = saved;
        List<Change> news = new ArrayList<>();
        for (Contract contract : saved.contracts()) {
            if (!contract.open()) {
                continue;
            }
            Contract current = refreshed(contract);
            Contract judged = judged(current, now);
            if (judged != current) {
                news.add(new Change(Step.ENDED, judged));
            }
            if (!judged.equals(contract)) {
                next = next.with(judged);
            }
        }
        List<Contract> kept = next.contracts().stream()
                .filter(contract -> !old(contract, now))
                .toList();
        if (!kept.equals(saved.contracts())) {
            commit(new SavedContracts(kept), news);
        }
    }

    // The contract as it stands at that second: ended if something ended it, or the same object.
    private Contract judged(Contract contract, long now) {
        boolean signed = contract.state() == State.SIGNED;
        for (Side side : Side.values()) {
            if (groups.gone(contract.parties().get(side).groupId())) {
                return signed
                        ? broken(contract, side, now, "disbanding")
                        : contract.ended(State.CANCELLED, now, name(contract, side) + " disbanded");
            }
        }
        if (contract.parties().values().stream()
                .anyMatch(party -> groups.find(party.groupId()).isEmpty())) {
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
        Optional<Relation> war = war(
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
    private Contract refreshed(Contract contract) {
        Contract next = contract;
        for (Side side : Side.values()) {
            Party party = contract.parties().get(side);
            Optional<Group> group = groups.find(party.groupId());
            if (group.isPresent()) {
                next = next.with(side, party(group.get(), party.signed()));
            }
        }
        return next;
    }

    private static boolean old(Contract contract, long now) {
        // One that still holds items is never forgotten.
        return !contract.open()
                && contract.held().isEmpty()
                && now - contract.history().getLast().at() > KEPT_FOR;
    }

    // The contract, if the player may act for the group and it is in that state.
    private Result<Contract> own(PlayerId player, String groupId, String contractId, State state) {
        Result<Group> group = groups.allowed(player, groupId, Group.Permission.CONTRACTS);
        if (!group.isSuccess()) {
            return Result.failure(group.error());
        }
        Optional<Contract> contract = saved.find(contractId);
        if (contract.isEmpty()) {
            return Result.failure(notFound());
        }
        if (contract.get().sideOf(groupId).isEmpty()) {
            return Result.failure(Error.forbidden("Contract.NotYours", "Your group is not part of that contract."));
        }
        // It may be over since the last look, so an offer cannot be signed in between.
        Contract current = contract.get();
        return current.state() == state && judged(current, now()) == current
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

    private Optional<Relation> war(String groupId, String otherGroupId) {
        return groups.wars().stream()
                .filter(war -> Set.of(war.first(), war.second()).equals(Set.of(groupId, otherGroupId)))
                .findFirst();
    }

    private Result<Contract> change(Step step, Contract contract) {
        return commit(saved.with(contract), List.of(new Change(step, contract)))
                ? Result.success(contract)
                : Result.failure(Error.failure(
                        "Contract.NotSaved", "The server cannot save contracts right now, so nothing changed."));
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

    private long now() {
        return clock.instant().getEpochSecond();
    }

    private static Error notFound() {
        return Error.notFound("Contract.NotFound", "There is no such contract.");
    }

    private static Error wrongState() {
        return Error.validation("Contract.WrongState", "That is not possible with this contract any more.");
    }

    private static Error atWar() {
        return Error.validation("Contract.AtWar", "The groups are at war. They need peace first.");
    }

    private static Error tooMany() {
        return Error.validation("Contract.TooMany", "Your group has too many open contracts.");
    }
}
