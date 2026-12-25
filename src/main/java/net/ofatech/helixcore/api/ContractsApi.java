package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.ItemMove;

/**
 * Contracts between two groups that the server judges by itself.
 *
 * <p>A player acts for a group they may sign contracts for. Without that permission a call fails with {@code
 * Group.NotOwner} or {@code Group.NoPermission}. Any change can fail with {@code Contract.NotSaved}, and then nothing
 * changed.
 */
public interface ContractsApi {

    /** @return how many entries in the saved contracts cannot be read, for admins */
    int damaged();

    /** @return a line saying contracts.json could not be read and what its copy is called; empty otherwise */
    String setAside();

    /**
     * Proposes a contract. Both groups still have to sign it, the offering one too.
     *
     * @param groupId the group that offers, on the side {@link Contract.Offer#offeredBy()} names
     * @param otherGroupId the group it is offered to
     * @return the contract, or {@code Group.NotFound} also for the group to fight, {@code Contract.AtWar} for non-aggression during a war, {@code
     *     Contract.TooMany}, {@code Contract.UnknownTerm}, {@code Contract.ItemsOff} or {@code Contract.BadOffer}
     */
    Result<Contract> offer(PlayerId player, String groupId, String otherGroupId, Contract.Offer offer);

    /**
     * Signs an offer. It starts to count once both have signed.
     *
     * @return the contract, or {@code Contract.NotFound}, {@code Contract.NotYours}, {@code Contract.WrongState}, {@code
     *     Contract.NotPaidUp} while either side still owes items, {@code Contract.ItemsOff}, {@code Contract.AtWar} or
     *     {@code Contract.TooMany}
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
     * Hands in the stack the player holds, at most what their group still owes: the payment or deposit before the
     * signing, the goods after it. On an offer it clears both signatures. The last goods fulfil a delivery.
     *
     * @return the contract once the items are safe. Otherwise {@code Contract.ItemsOff}, {@code Contract.NotFound},
     *     {@code Contract.NotYours}, {@code Contract.WrongState}, {@code Contract.NothingOwed}, {@code
     *     Contract.WrongItem}, {@code Contract.Worn}, {@code Contract.Moving} or another reason nothing was taken.
     *     {@code Contract.NotSavedYet} is the one case where the items did leave the bag; the contract gets them later
     */
    CompletableFuture<Result<Contract>> handIn(PlayerId player, String groupId, String contractId);

    /**
     * Gives the player what waits for their group, one stack after another until the bag is full. This works while
     * contracts with items are switched off too.
     *
     * @param groupId blank for the player's own list, which holds what was left for a group of theirs that is gone
     * @return how many stacks they got
     */
    CompletableFuture<Result<Integer>> collect(PlayerId player, String groupId);

    /** What waits to be collected, by {@code group:} and the group's id, or {@code player:} and the player's id. */
    Map<String, List<Contract.Held>> collections();

    /**
     * Cancels an offer or a signed contract without asking the groups.
     *
     * @return the contract, or {@code Contract.NotFound} or {@code Contract.WrongState}
     */
    Result<Contract> cancelByAdmin(String contractId);

    /** Every item move that is not over, the oldest first. Most end by themselves; a crash can leave one behind. */
    List<UnfinishedMove> unfinishedMoves();

    /**
     * Settles a move that a crash left behind. It cannot go against what the player's file is known to say.
     *
     * @param moved whether the items did move; a wrong answer loses or doubles them
     * @param by who decides, for the history of the contract
     * @return the move, or {@code Contract.NoSuchMove}, {@code Contract.StillMoving}, {@code Contract.FileSaysMoved} or
     *     {@code Contract.FileSaysNotMoved}
     */
    Result<ItemMove> settle(long moveNumber, boolean moved, String by);

    /**
     * Adds a kind of contract that your mod judges: call {@link #fulfilled} or {@link #broken} with the same mod id when it is decided. One
     * that is still open at its end date is broken by the side that had to do something, or cancelled if no mod
     * registers its term any more.
     *
     * @param modId the mod that adds it
     * @param priority the highest one is used when several mods add the same id
     * @return close it to take the term away again
     */
    Subscription register(String modId, int priority, Term term);

    /** Every kind of contract there is, by id. HelixCore's own three are among them. */
    List<Term> terms();

    /**
     * Ends a signed contract as done, so the doer gets the payment.
     *
     * @param modId the mod that registered the term, so no mod ends another's by mistake
     * @return the contract, or {@code Contract.NotFound}, {@code Contract.WrongState}, {@code Contract.UnknownTerm} if
     *     no mod registers its term, {@code Contract.BuiltIn} for a term HelixCore judges itself, or {@code
     *     Contract.NotYourTerm} if the term in use is another mod's
     */
    Result<Contract> fulfilled(String modId, String contractId);

    /**
     * Ends a signed contract as broken by one of its groups.
     *
     * @return the contract, or what {@link #fulfilled} answers, or {@code Contract.NotYours} if that group is not part
     *     of it
     */
    Result<Contract> broken(String modId, String contractId, String groupId);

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
     * A kind of contract.
     *
     * @param id such as {@code mymod:escort}; upper and lower case are the same
     * @param text what is agreed, shown to both groups before they sign
     */
    record Term(String id, String name, String text) {

        public Term {
            Guard.notBlank(id, "id");
            Guard.notBlank(name, "name");
            Guard.notBlank(text, "text");
        }
    }

    /** A move that is not over, and what the player's file is known to say about it. */
    record UnfinishedMove(ItemMove move, ItemMove.Seen seen) {}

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
