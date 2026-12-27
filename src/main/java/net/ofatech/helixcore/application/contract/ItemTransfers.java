package net.ofatech.helixcore.application.contract;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ContractsApi.UnfinishedMove;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Held;
import net.ofatech.helixcore.domain.model.contract.Contract.Owed;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.contract.ItemMove.Seen;
import net.ofatech.helixcore.domain.model.contract.ItemMove.Way;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.ports.ItemMover;
import net.ofatech.helixcore.domain.ports.ItemMover.Stack;

/**
 * Moves the items of contracts between bags and the contracts' save, one stack at a time.
 *
 * <p>The two are different files, so a crash can fall between them. Each move is therefore recorded first, then done
 * once, and its record goes only when both files have it. A move is never repeated: what a crash leaves behind is
 * settled by an admin, who sees what the player's file says.
 */
public final class ItemTransfers {

    /** Seconds without an answer after which a move counts as stuck. */
    static final long STUCK_AFTER = 60;

    private final ContractService contracts;
    private final ItemMover mover;
    private final Executor executor;
    private final BiConsumer<String, Throwable> errors;

    /** Players something is being moved for right now. */
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();
    /** By move number; one that is in here for nobody busy is unknown. */
    private final Map<Long, Seen> seen = new ConcurrentHashMap<>();
    /** Stuck moves the log has named. */
    // Moves whose player is being saved again right now.
    private final Set<Long> saving = ConcurrentHashMap.newKeySet();

    private final Set<Long> toldStuck = ConcurrentHashMap.newKeySet();
    /** Moves that are over but for our own write. */
    private final Set<Long> unwritten = ConcurrentHashMap.newKeySet();
    /** Players whose bag came from their file since they last left. Guarded by this. */
    private final Set<UUID> fromFile = new HashSet<>();
    /** Players who left while something was being moved for them. Guarded by this. */
    private final Set<UUID> leftMeanwhile = new HashSet<>();

    /** The creature's side of a gear move. */
    interface Creatures {
        /** Writes the move into the creature's record; false when it cannot be written. */
        boolean record(ItemMove move);

        /** The move is closed. */
        void closed(ItemMove move);
    }

    private volatile Creatures creatures;

    void keeps(Creatures next) {
        creatures = next;
    }

    /**
     * @param executor where the contracts are saved, so that no world waits for the disk
     */
    public ItemTransfers(
            ContractService contracts, ItemMover mover, Executor executor, BiConsumer<String, Throwable> errors) {
        this.contracts = contracts;
        this.mover = mover;
        this.executor = executor;
        this.errors = errors;
    }

    /**
     * Hands in the stack a player holds, at most what is still missing.
     *
     * @return what was handed in, or why nothing was
     */
    public CompletableFuture<Result<Held>> handIn(
            PlayerId player, String contractId, Contract.Side side, Contract.Part part) {
        return alone(player, Result.failure(moving()), () -> {
            SavedContracts now = contracts.saved();
            if (now.moveOf(player.value()).isPresent()) {
                return CompletableFuture.completedFuture(Result.failure(moving()));
            }
            Result<Owed> owed = owed(now, contractId, side, part);
            if (!owed.isSuccess()) {
                return CompletableFuture.completedFuture(Result.failure(owed.error()));
            }
            return mover.inHand(player, owed.value().count())
                    .thenComposeAsync(hand -> handIn(player, contractId, owed.value(), hand), executor);
        });
    }

    private CompletableFuture<Result<Held>> handIn(PlayerId player, String contractId, Owed owed, Result<Stack> hand) {
        if (!hand.isSuccess()) {
            return CompletableFuture.completedFuture(Result.failure(hand.error()));
        }
        Stack stack = hand.value();
        if (!stack.item().itemId().equalsIgnoreCase(owed.itemId())) {
            return refused("Contract.WrongItem", "The contract asks for " + owed.itemId() + ".");
        }
        if (stack.worn()) {
            return refused("Contract.Worn", "Worn items are not accepted.");
        }
        Result<ItemMove> begun = begin(player, saved -> {
            String groupId = saved.find(contractId)
                    .map(contract -> contract.parties().get(owed.side()).groupId())
                    .orElse("");
            // Asked again: reading the hand took a while.
            Result<?> may = contracts.mayHandle(player, groupId);
            if (!may.isSuccess()) {
                return Result.failure(may.error());
            }
            // Somebody else may have handed in the same thing since.
            Result<Owed> still = owed(saved, contractId, owed.side(), owed.part());
            if (!still.isSuccess()) {
                return Result.failure(still.error());
            }
            if (stack.count() > still.value().count()) {
                return Result.failure(Error.validation(
                        "Contract.Changed",
                        Text.key(
                                "helixcore.refusal.contract_changed",
                                "Somebody else just handed something in. Look again before you do.")));
            }
            String list = SavedContracts.ofGroup(saved.find(contractId)
                    .orElseThrow()
                    .parties()
                    .get(owed.side())
                    .groupId());
            return Result.success(new ItemMove(
                    saved.nextMoveNumber(contracts.now()),
                    Way.IN,
                    player.value(),
                    contractId,
                    owed.side(),
                    owed.part(),
                    list,
                    stack.item(),
                    stack.count(),
                    contracts.now()));
        });
        if (!begun.isSuccess()) {
            return CompletableFuture.completedFuture(Result.failure(begun.error()));
        }
        ItemMove move = begun.value();
        return end(move, mover.take(player, stack, move.number())).thenApply(end -> switch (end) {
            case MOVED -> Result.success(new Held(move.number(), move.side(), move.part(), move.item(), move.count()));
            case NOT_MOVED ->
                Result.failure(Error.validation(
                        "Contract.NothingMoved",
                        Text.key(
                                "helixcore.refusal.contract_nothing_moved",
                                "That stack is not in your hand any more, so nothing was moved.")));
            case UNFINISHED ->
                Result.failure(
                        Error.failure(
                                "Contract.NotSavedYet",
                                Text.key(
                                        "helixcore.refusal.contract_not_saved_yet",
                                        "The items left your bag, but could not be saved yet. The contract gets them once they are.")));
        });
    }

    /**
     * Gives a player the stacks of a list, one after the other, until the bag is full.
     *
     * @param owner whose list, from {@link SavedContracts#ofGroup} or {@link SavedContracts#ofPlayer}
     * @return how many stacks they got
     */
    public CompletableFuture<Integer> collect(PlayerId player, String owner) {
        return alone(
                player,
                0,
                () -> CompletableFuture.completedFuture(0)
                        .thenComposeAsync(none -> collect(player, owner, none), executor));
    }

    private CompletableFuture<Integer> collect(PlayerId player, String owner, int given) {
        Result<ItemMove> begun = begin(player, saved -> {
            // Asked before every stack, as each takes a while. A player's own list needs no right.
            if (!owner.equals(SavedContracts.ofPlayer(player.value()))) {
                Result<?> may = contracts.mayHandle(player, SavedContracts.groupOf(owner));
                if (!may.isSuccess()) {
                    return Result.failure(may.error());
                }
            }
            List<Held> list = saved.listOf(owner);
            if (list.isEmpty()) {
                return Result.failure(Error.notFound(
                        "Contract.NothingToCollect",
                        Text.key("helixcore.refusal.contract_nothing_to_collect", "There is nothing to collect.")));
            }
            Held first = list.getFirst();
            return Result.success(new ItemMove(
                    saved.nextMoveNumber(contracts.now()),
                    Way.OUT,
                    player.value(),
                    "",
                    first.from(),
                    first.part(),
                    owner,
                    first.item(),
                    first.count(),
                    contracts.now()));
        });
        if (!begun.isSuccess()) {
            return CompletableFuture.completedFuture(given);
        }
        ItemMove move = begun.value();
        return end(move, mover.give(player, move.item(), move.number()))
                .thenComposeAsync(
                        end -> end == End.MOVED
                                ? collect(player, owner, given + 1)
                                : CompletableFuture.completedFuture(given),
                        executor);
    }

    /** Every move that is not over, the oldest first. */
    public List<UnfinishedMove> unfinished() {
        return contracts.saved().moves().stream()
                .map(move -> new UnfinishedMove(move, seen(move)))
                .toList();
    }

    /**
     * An admin's answer to a move that a crash left behind. It cannot go against what the player's file says.
     *
     * @param moved whether the items did move
     * @param by who decided it, for the history of the contract
     */
    public Result<ItemMove> settle(long number, boolean moved, String by) {
        Result<UnfinishedMove> may = maySettle(number, moved);
        if (!may.isSuccess()) {
            return Result.failure(may.error());
        }
        ItemMove move = may.value().move();
        String text = by + " decided that " + move.count() + " " + move.item().itemId()
                + (moved ? " moved" : " did not move");
        Result<SavedContracts> written = close(
                move,
                moved,
                next -> next.find(move.contractId())
                        .map(contract -> next.with(contract.settled(contracts.now(), text)))
                        .orElse(next));
        if (!written.isSuccess()) {
            return Result.failure(written.error());
        }
        forget(number);
        return Result.success(move);
    }

    /** What {@link #settle} would refuse, without settling anything. */
    Result<UnfinishedMove> maySettle(long number, boolean moved) {
        Optional<ItemMove> move = contracts.saved().move(number);
        if (move.isEmpty()) {
            return Result.failure(noSuchMove());
        }
        boolean in = move.get().way() == Way.IN;
        Seen known = seen(move.get());
        switch (known) {
            case RUNNING, UNSAVED -> {
                return Result.failure(Error.validation(
                        "Contract.StillMoving",
                        Text.key(
                                "helixcore.refusal.contract_still_moving",
                                "The server is still saving this move and finishes it by itself.")));
            }
            case MOVED -> {
                if (!moved) {
                    return Result.failure(Error.validation(
                            "Contract.FileSaysMoved",
                            in
                                    ? Text.key(
                                            "helixcore.refusal.contract_file_says_moved_in",
                                            "The player's file shows that the items left the bag.")
                                    : Text.key(
                                            "helixcore.refusal.contract_file_says_moved_out",
                                            "The player's file shows that the items arrived in the bag.")));
                }
            }
            case NOT_MOVED -> {
                if (moved) {
                    return Result.failure(Error.validation(
                            "Contract.FileSaysNotMoved",
                            in
                                    ? Text.key(
                                            "helixcore.refusal.contract_file_says_not_moved_in",
                                            "The player's file shows that the items are still in the bag.")
                                    : Text.key(
                                            "helixcore.refusal.contract_file_says_not_moved_out",
                                            "The player's file shows that the items never reached the bag.")));
                }
            }
            case UNKNOWN -> {
                // Only the admin can tell.
            }
        }
        return Result.success(new UnfinishedMove(move.get(), known));
    }

    /** A player is in a world: right after connecting, but also after changing worlds. */
    public void joined(PlayerId player) {
        if (contracts.saved().moveOf(player.value()).isPresent()) {
            synchronized (this) {
                fromFile.add(player.value());
            }
            askTheFile(player);
        }
    }

    public synchronized void left(PlayerId player) {
        fromFile.remove(player.value());
        if (busy.contains(player.value())) {
            leftMeanwhile.add(player.value());
        }
        // Whatever the last save of the player held, only their file can tell now.
        contracts.saved().moveOf(player.value()).ifPresent(move -> seen.remove(move.number(), Seen.UNSAVED));
    }

    /** Called every half a minute: tries the saves again that failed. It never moves anything. */
    public void tick() {
        for (UnfinishedMove one : unfinished()) {
            ItemMove move = one.move();
            PlayerId player = PlayerId.of(move.player());
            if ((one.seen() == Seen.RUNNING || one.seen() == Seen.UNSAVED)
                    && contracts.now() - move.at() >= STUCK_AFTER
                    && toldStuck.add(move.number())) {
                // Never timed out: it may still move, and deciding it here could double the items.
                errors.accept(
                        "Item move " + move.number() + " of player " + move.player()
                                + " is stuck. See /hx-item-moves; after a restart the player's file answers it.",
                        new IllegalStateException("No answer"));
            }
            if (unwritten.contains(move.number())) {
                finish(move, one.seen() == Seen.MOVED);
            } else if (one.seen() == Seen.UNSAVED && saving.add(move.number())) {
                mover.save(player)
                        .whenCompleteAsync(
                                (saved, failure) -> {
                                    saving.remove(move.number());
                                    // They may have left meanwhile; then the next join answers it.
                                    if (failure == null && saved && seen(move) == Seen.UNSAVED) {
                                        finish(move, true);
                                    }
                                },
                                executor);
            } else if (one.seen() == Seen.UNKNOWN) {
                askTheFile(player);
            }
        }
    }
    // While a move is unfinished no other begins, so the number that came with the bag answers for exactly that move.
    private void askTheFile(PlayerId player) {
        Optional<ItemMove> move = contracts.saved().moveOf(player.value()).filter(one -> seen(one) == Seen.UNKNOWN);
        if (move.isEmpty()) {
            return;
        }
        long number = move.get().number();
        mover.lastNumber(player)
                .thenAcceptAsync(
                        last -> {
                            boolean moved;
                            synchronized (this) {
                                if (last.isEmpty()
                                        || !fromFile.contains(player.value())
                                        || contracts.saved().move(number).isEmpty()) {
                                    return;
                                }
                                moved = last.get() >= number;
                                seen.putIfAbsent(number, moved ? Seen.MOVED : Seen.NOT_MOVED);
                            }
                            // Nothing is left to ask an admin about a creature's gear: the record is written now.
                            if (move.get().creature() != null) {
                                finish(move.get(), moved);
                            }
                        },
                        executor);
    }

    private Seen seen(ItemMove move) {
        Seen known = seen.get(move.number());
        if (known != null) {
            return known;
        }
        return busy.contains(move.player()) ? Seen.RUNNING : Seen.UNKNOWN;
    }

    // One thing at a time for each player, from the first look to the last write.
    <T> CompletableFuture<T> alone(
            PlayerId player, T otherwise, java.util.function.Supplier<CompletableFuture<T>> work) {
        if (!busy.add(player.value())) {
            return CompletableFuture.completedFuture(otherwise);
        }
        CompletableFuture<T> done;
        try {
            done = work.get();
        } catch (RuntimeException e) {
            done = CompletableFuture.failedFuture(e);
        }
        return done.whenComplete((result, failure) -> {
            synchronized (this) {
                busy.remove(player.value());
                leftMeanwhile.remove(player.value());
            }
        });
    }

    private Result<ItemMove> begin(PlayerId player, Function<SavedContracts, Result<ItemMove>> next) {
        return contracts
                .update(saved -> saved.moveIsOpen(player.value())
                        ? Result.failure(moving())
                        : next.apply(saved).map(saved::begun))
                .map(saved -> saved.moveOf(player.value()).orElseThrow());
    }

    enum End {
        MOVED,
        NOT_MOVED,
        UNFINISHED
    }

    CompletableFuture<End> end(ItemMove move, CompletableFuture<Boolean> doing) {
        return doing.handleAsync(
                (moved, failure) -> {
                    if (failure != null) {
                        uncertain(move, failure);
                        return End.UNFINISHED;
                    }
                    if (!finish(move, moved)) {
                        return End.UNFINISHED;
                    }
                    return moved ? End.MOVED : End.NOT_MOVED;
                },
                executor);
    }

    private void uncertain(ItemMove move, Throwable failure) {
        synchronized (this) {
            if (leftMeanwhile.contains(move.player())) {
                // If they are back already, their number may be from this very move: wait for the next join.
                fromFile.remove(move.player());
            } else {
                seen.put(move.number(), Seen.UNSAVED);
            }
        }
        errors.accept("Could not save a player after moving items, move " + move.number(), failure);
    }

    private boolean finish(ItemMove move, boolean moved) {
        if (close(move, moved, next -> next).isSuccess()
                || contracts.saved().move(move.number()).isEmpty()) {
            forget(move.number());
            return true;
        }
        seen.put(move.number(), moved ? Seen.MOVED : Seen.NOT_MOVED);
        unwritten.add(move.number());
        return false;
    }

    // A creature's record is written before its move is closed, so a crash never loses or doubles the item.
    private Result<SavedContracts> close(ItemMove move, boolean moved, UnaryOperator<SavedContracts> after) {
        boolean gear = move.creature() != null;
        Result<SavedContracts> written = contracts.update(saved -> {
            if (saved.move(move.number()).isEmpty()) {
                return Result.failure(noSuchMove());
            }
            if (gear && moved && (creatures == null || !creatures.record(move))) {
                return Result.failure(Error.failure(
                        "Gear.NotSaved",
                        Text.key(
                                "helixcore.refusal.gear_not_saved",
                                "The server cannot save right now, so nothing changed.")));
            }
            return Result.success(after.apply(saved.finished(move.number(), moved)));
        });
        if (written.isSuccess() && gear && creatures != null) {
            creatures.closed(move);
        }
        return written;
    }

    private void forget(long number) {
        unwritten.remove(number);
        seen.remove(number);
    }

    // What a side still has to hand in, without what is on its way.
    private Result<Owed> owed(SavedContracts saved, String contractId, Contract.Side side, Contract.Part part) {
        // One past its end date is open only until what was on its way before has arrived.
        Optional<Contract> found = saved.find(contractId)
                .filter(Contract::open)
                .filter(contract -> contract.endsAt() == 0 || contracts.now() < contract.endsAt());
        if (found.isEmpty()) {
            return Result.failure(ContractService.wrongState());
        }
        int onTheWay = saved.moves().stream()
                .filter(move -> move.contractId().equals(contractId) && move.side() == side && move.part() == part)
                .mapToInt(ItemMove::count)
                .sum();
        int missing = found.get().missing(side, part) - onTheWay;
        return found.get().offer().owed().stream()
                .filter(one -> missing > 0 && one.side() == side && one.part() == part)
                .findFirst()
                .map(one -> Result.success(new Owed(side, part, one.itemId(), missing)))
                .orElseGet(() -> Result.failure(Error.validation(
                        "Contract.NothingOwed",
                        Text.key(
                                "helixcore.refusal.contract_nothing_owed_other",
                                "Your group has nothing left to hand in there."))));
    }

    private static CompletableFuture<Result<Held>> refused(String code, String text) {
        return CompletableFuture.completedFuture(Result.failure(Error.validation(code, text)));
    }

    private static Error noSuchMove() {
        return Error.notFound(
                "Contract.NoSuchMove",
                Text.key("helixcore.refusal.contract_no_such_move", "That move is over already."));
    }

    private static Error moving() {
        return Error.validation(
                "Contract.Moving",
                Text.key("helixcore.refusal.contract_moving", "Your last items are still on their way."));
    }
}
