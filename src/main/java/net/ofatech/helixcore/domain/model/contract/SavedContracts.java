package net.ofatech.helixcore.domain.model.contract;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.contract.Contract.Held;

/**
 * Everything about contracts that is kept between server runs.
 *
 * @param contracts every contract, in the order they were offered
 * @param lists the stacks that wait to be collected, the first to go first
 * @param moves the moves that are not finished
 * @param lastMove the number of the last move there was
 */
public record SavedContracts(List<Contract> contracts, List<Listed> lists, List<ItemMove> moves, long lastMove) {

    public static final SavedContracts EMPTY = new SavedContracts(List.of());

    /**
     * A stack that waits to be collected.
     *
     * @param owner whose it is, from {@link #ofGroup} or {@link #ofPlayer}
     */
    public record Listed(String owner, Held stack) {

        public Listed {
            Guard.notBlank(owner, "owner");
            Guard.notNull(stack, "stack");
        }
    }

    public SavedContracts {
        contracts = List.copyOf(contracts);
        lists = List.copyOf(lists);
        moves = List.copyOf(moves);
    }

    public SavedContracts(List<Contract> contracts) {
        this(contracts, List.of(), List.of(), 0);
    }

    public static String ofGroup(String groupId) {
        return "group:" + groupId;
    }

    /** The group of a list from {@link #ofGroup}. */
    public static String groupOf(String owner) {
        return owner.substring("group:".length());
    }

    public static String ofPlayer(UUID player) {
        return "player:" + player;
    }

    public Optional<Contract> find(String id) {
        return contracts.stream().filter(contract -> contract.id().equals(id)).findFirst();
    }

    /** The unfinished move of a player, who never has more than one. */
    public Optional<ItemMove> moveOf(UUID player) {
        return moves.stream().filter(move -> move.player().equals(player)).findFirst();
    }

    public Optional<ItemMove> move(long number) {
        return moves.stream().filter(move -> move.number() == number).findFirst();
    }

    /** The stacks that wait in one list. */
    public List<Held> listOf(String owner) {
        return lists.stream()
                .filter(one -> one.owner().equals(owner))
                .map(Listed::stack)
                .toList();
    }

    /** A player has one unfinished move at most, whatever kind it is. */
    public boolean moveIsOpen(UUID player) {
        return moveOf(player).isPresent();
    }

    /**
     * One counter for every kind of move: a bag remembers only the last number, so a later move must be higher.
     *
     * @param now the current second; numbers still rise if this file is lost, while bags remember the old ones
     */
    public long nextMoveNumber(long now) {
        return Math.max(lastMove + 1, now * 1000);
    }

    /** The same with that contract added, or in the place of its earlier version. */
    public SavedContracts with(Contract contract) {
        List<Contract> next = new ArrayList<>(contracts);
        next.replaceAll(one -> one.id().equals(contract.id()) ? contract : one);
        if (find(contract.id()).isEmpty()) {
            next.add(contract);
        }
        return withContracts(next);
    }

    /** The same with a contract over and every stack it held in the list of the group that gets it. */
    public SavedContracts ended(Contract contract, Contract.Ending ending, long now, String text) {
        Map<Long, Contract.Side> receivers = Payout.of(contract, ending);
        List<Listed> listed = new ArrayList<>(lists);
        for (Held stack : contract.held()) {
            Contract.Party receiver = contract.parties().get(receivers.get(stack.number()));
            listed.add(new Listed(ofGroup(receiver.groupId()), stack));
        }
        return new SavedContracts(contracts, listed, moves, lastMove).with(contract.ended(ending, now, text));
    }

    public SavedContracts withContracts(List<Contract> next) {
        return new SavedContracts(next, lists, moves, lastMove);
    }

    /** The same with a move begun; a stack that is collected leaves its list. */
    public SavedContracts begun(ItemMove move) {
        List<Listed> left = new ArrayList<>(lists);
        if (move.creature() == null && move.way() == ItemMove.Way.OUT) {
            left.stream()
                    .filter(one -> one.owner().equals(move.owner()))
                    .findFirst()
                    .ifPresent(left::remove);
        }
        List<ItemMove> next = new ArrayList<>(moves);
        next.add(move);
        return new SavedContracts(contracts, left, next, move.number());
    }

    /**
     * The same with a move over and its stack in the one place it belongs.
     *
     * @param moved whether the player's file has the move
     */
    public SavedContracts finished(long number, boolean moved) {
        Optional<ItemMove> found = move(number);
        if (found.isEmpty()) {
            return this;
        }
        ItemMove move = found.get();
        List<ItemMove> left = new ArrayList<>(moves);
        left.remove(move);
        SavedContracts next = new SavedContracts(contracts, lists, left, lastMove);
        boolean in = move.way() == ItemMove.Way.IN;
        if (move.creature() != null || in != moved) {
            // It is in the bag.
            return next;
        }
        Optional<Contract> contract = find(move.contractId()).filter(Contract::open);
        if (in && contract.isPresent()) {
            return next.with(contract.get().handedIn(move.stack()));
        }
        List<Listed> listed = new ArrayList<>(lists);
        listed.add(in ? listed.size() : 0, new Listed(move.owner(), move.stack()));
        return new SavedContracts(contracts, listed, left, lastMove);
    }

    /** The same with everything in one list moved to another. */
    public SavedContracts handedOver(String from, String to) {
        return new SavedContracts(
                contracts,
                lists.stream()
                        .map(one -> one.owner().equals(from) ? new Listed(to, one.stack()) : one)
                        .toList(),
                moves,
                lastMove);
    }
}
