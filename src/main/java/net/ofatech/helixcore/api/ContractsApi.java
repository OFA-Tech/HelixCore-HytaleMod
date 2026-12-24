package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.contract.Contract;

/**
 * Contracts between two groups that the server judges by itself.
 *
 * <p>A player acts for a group they may sign contracts for. Without that permission a call fails with {@code
 * Group.NotOwner} or {@code Group.NoPermission}. Any change can fail with {@code Contract.NotSaved}, and then nothing
 * changed.
 */
public interface ContractsApi {

    /**
     * Proposes a contract. Both groups still have to sign it, the offering one too.
     *
     * @param groupId the group that offers, on the side {@link Contract.Offer#offeredBy()} names
     * @param otherGroupId the group it is offered to
     * @return the contract, or {@code Group.NotFound}, {@code Contract.AtWar} for non-aggression during a war, {@code
     *     Contract.TooMany}, {@code Contract.UnknownTerm}, {@code Contract.ItemsOff} or {@code Contract.BadOffer}
     */
    Result<Contract> offer(PlayerId player, String groupId, String otherGroupId, Contract.Offer offer);

    /**
     * Signs an offer. It starts to count once both have signed.
     *
     * @return the contract, or {@code Contract.NotFound}, {@code Contract.NotYours}, {@code Contract.WrongState}, {@code
     *     Contract.NotPaidUp} while either side still owes items, {@code Contract.AtWar} or {@code Contract.TooMany}
     */
    Result<Contract> sign(PlayerId player, String groupId, String contractId);

    /**
     * Takes back or turns down an offer that not both have signed.
     *
     * @return the contract, or {@code Contract.NotFound}, {@code Contract.NotYours} or {@code Contract.WrongState}
     */
    Result<Contract> withdraw(PlayerId player, String groupId, String contractId);

    /**
     * Asks to cancel a signed contract, or agrees to it. It ends once both sides want that.
     *
     * @return the contract, or {@code Contract.NotFound}, {@code Contract.NotYours} or {@code Contract.WrongState}
     */
    Result<Contract> cancel(PlayerId player, String groupId, String contractId);

    /**
     * Cancels an offer or a signed contract without asking the groups.
     *
     * @return the contract, or {@code Contract.NotFound} or {@code Contract.WrongState}
     */
    Result<Contract> cancelByAdmin(String contractId);

    /** Every contract and offer of a group, the newest first. Ended ones are kept for 90 days. */
    List<Contract> of(String groupId);

    /** Every contract and offer there is, the newest first. */
    List<Contract> all();

    Optional<Contract> find(String contractId);

    /**
     * Hears of every change to a contract, on a thread of its own and in order.
     *
     * @param listener it can call this API, but not touch a world directly
     */
    void onChange(Consumer<Change> listener);

    /**
     * @param contract as it is after the change
     */
    record Change(Step step, Contract contract) {}

    /** What happened to a contract. */
    enum Step {
        OFFERED,
        /** One side signed, handed something in, or wants to cancel. */
        CHANGED,
        /** Both signed: it counts from now on. */
        SIGNED,
        /** Goods came in, or a member of the target was defeated. */
        PROGRESS,
        /** Fulfilled, broken, cancelled or expired; its state says which. */
        ENDED
    }
}
