package net.ofatech.helixcore.application.contract;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ContractsApi.UnfinishedMove;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.contract.ItemMove.Seen;
import net.ofatech.helixcore.domain.model.contract.ItemMove.Way;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;

/**
 * What the admin commands and the tab "All groups" do about contracts and unfinished item moves.
 *
 * <p>A number means what the admin was last shown under it.
 */
public final class ContractAdmin {

    /** What an admin must know before answering for a move nobody knows the end of. */
    public static final String WARNING =
            "A wrong answer loses or doubles the items. Waiting until the player joins gives the answer.";

    private static final long CONFIRM_SECONDS = 30;

    private record Asked(long move, boolean moved, Seen seen, long until) {}

    private final ContractService contracts;
    private final ContractWords words;
    private final Function<UUID, String> names;
    private final Consumer<String> log;
    private final Clock clock;
    private final Map<PlayerId, List<String>> shownContracts = new ConcurrentHashMap<>();
    private final Map<PlayerId, List<Long>> shownMoves = new ConcurrentHashMap<>();
    private final Map<PlayerId, Asked> asked = new ConcurrentHashMap<>();

    /**
     * @param names what to call a player, online or not
     * @param log the server log
     */
    public ContractAdmin(
            ContractService contracts,
            ContractWords words,
            Function<UUID, String> names,
            Consumer<String> log,
            Clock clock) {
        this.contracts = contracts;
        this.words = words;
        this.names = names;
        this.log = log;
        this.clock = clock;
    }

    /** Lists every open contract with a number, for {@link #end(PlayerId, String)}. */
    public String contracts(PlayerId admin) {
        List<Contract> open = contracts.all().stream().filter(Contract::open).toList();
        shownContracts.put(admin, open.stream().map(Contract::id).toList());
        List<String> lines = new ArrayList<>();
        for (Contract contract : open) {
            lines.add((lines.size() + 1) + ". " + about(contract));
        }
        return lines.isEmpty() ? "There are no open contracts." : String.join("\n", lines);
    }

    /** What was agreed and how it stands. */
    public String about(Contract contract) {
        return words.terms(contract) + " " + words.status(contract);
    }

    /** Such as "Delivery". */
    public String kind(Contract contract) {
        return words.kind(contract);
    }

    public String end(PlayerId admin, String number) {
        return numbered(shownContracts.get(admin), number)
                .map(id -> cancel(admin, id))
                .orElse("There is no contract " + number + " in the list you were shown. Use /hx-contracts-all.");
    }

    /** Cancels a contract by its id. */
    public String cancel(PlayerId admin, String contractId) {
        Result<Contract> ended = contracts.cancelByAdmin(contractId);
        return ended.isSuccess() ? words.status(ended.value()) : Refusals.said(admin, ended.error());
    }

    /** Lists every unfinished item move with a number, for {@link #settle(PlayerId, String, String)}. */
    public String moves(PlayerId admin) {
        List<UnfinishedMove> all = contracts.unfinishedMoves();
        shownMoves.put(admin, all.stream().map(one -> one.move().number()).toList());
        List<String> lines = new ArrayList<>();
        for (UnfinishedMove one : all) {
            lines.add((lines.size() + 1) + ". " + items(one.move()) + ". " + what(one));
        }
        return lines.isEmpty() ? "There are no unfinished item moves." : String.join("\n", lines);
    }

    /**
     * Says what an answer means; given again within 30 seconds, settles the move.
     *
     * @param answer {@code moved} or {@code not-moved}
     */
    public String settle(PlayerId admin, String number, String answer) {
        Asked before = asked.remove(admin);
        Optional<Long> found = numbered(shownMoves.get(admin), number);
        if (found.isEmpty()) {
            return "There is no move " + number + " in the list you were shown. Use /hx-item-moves.";
        }
        boolean moved = answer.equals("moved");
        if (!moved && !answer.equals("not-moved")) {
            return "The answer is moved or not-moved.";
        }
        long move = found.get();
        Result<UnfinishedMove> may = contracts.maySettle(move, moved);
        if (!may.isSuccess()) {
            return Refusals.said(admin, may.error());
        }
        if (before != null
                && before.move() == move
                && before.moved() == moved
                && before.seen() == may.value().seen()
                && now() <= before.until()) {
            return settle(admin, move, moved);
        }
        asked.put(admin, new Asked(move, moved, may.value().seen(), now() + CONFIRM_SECONDS));
        return items(may.value().move()) + ". " + what(may.value())
                + (may.value().seen() == Seen.UNKNOWN ? " " + WARNING : "") + " Use the command again within "
                + CONFIRM_SECONDS + " seconds to settle it as " + answer + ".";
    }

    /** Settles at once, for a button that asked twice. */
    public String settle(PlayerId admin, long move, boolean moved) {
        String by = names.apply(admin.value());
        Result<ItemMove> settled = contracts.settle(move, moved, by);
        if (!settled.isSuccess()) {
            return Refusals.said(admin, settled.error());
        }
        String answer = moved ? "moved" : "not moved";
        log.accept(by + " settled item move " + move + " as " + answer + ": " + items(settled.value()));
        return "Settled as " + answer + ": " + items(settled.value()) + ".";
    }

    /** Such as "10 Gold of Ana". */
    public String items(ItemMove move) {
        return move.count() + " " + move.item().itemId() + " of " + names.apply(move.player());
    }

    /** Where the items were going, and what the player's file says about it. */
    public String what(UnfinishedMove one) {
        ItemMove move = one.move();
        boolean in = move.way() == Way.IN;
        return (in ? "Handed in for " : "Collected from the list of ") + owner(move) + " " + ago(now() - move.at())
                + ": "
                + switch (one.seen()) {
                    case RUNNING ->
                        stuck(one)
                                ? "stuck: the server has not answered. Nothing decides it by itself; after a restart "
                                        + "the player's file answers it."
                                : "still going on, it ends by itself.";
                    case UNSAVED ->
                        stuck(one)
                                ? "stuck: saving the player has not worked. It is tried again; nothing else decides it."
                                : "the player is still being saved, it ends by itself.";
                    case MOVED ->
                        "the player's file shows that the items " + (in ? "left the bag." : "arrived in the bag.");
                    case NOT_MOVED ->
                        "the player's file shows that the items "
                                + (in ? "are still in the bag." : "never reached the bag.");
                    case UNKNOWN -> "it is not known whether the items moved.";
                };
    }

    /** A line about saved entries that could not be read; empty when there are none. */
    public String damaged() {
        int count = contracts.damaged();
        String lost = contracts.setAside();
        if (count == 0) {
            return lost;
        }
        return (lost.isEmpty() ? "" : lost + " ")
                + "Entries in contracts.json that could not be read: " + count
                + ". They stay in the file and nothing uses them until someone repairs them."
                + " A deal that should stop a faction's war or a group joining one may be among them.";
    }

    /** Whether a move has waited too long for the server's answer or for its player to be saved. */
    public boolean stuck(UnfinishedMove one) {
        return (one.seen() == ItemMove.Seen.RUNNING || one.seen() == ItemMove.Seen.UNSAVED)
                && now() - one.move().at() >= ItemTransfers.STUCK_AFTER;
    }

    /** Names every move the last run of the server left behind in the log. */
    public void logUnfinished() {
        for (UnfinishedMove one : contracts.unfinishedMoves()) {
            log.accept("An item move is not finished: " + items(one.move()) + ". " + what(one)
                    + " Admins settle it with /hx-item-moves.");
        }
    }

    private static String ago(long seconds) {
        long minutes = seconds / 60;
        return minutes < 2 ? "just now" : minutes < 120 ? minutes + " minutes ago" : minutes / 60 + " hours ago";
    }

    // A group with items on their way keeps its contracts, so its name is in one of them.
    private String owner(ItemMove move) {
        return contracts.all().stream()
                .flatMap(contract -> contract.parties().values().stream())
                .filter(party -> SavedContracts.ofGroup(party.groupId()).equals(move.owner()))
                .map(Contract.Party::name)
                .findFirst()
                .orElse("the player");
    }

    private static <T> Optional<T> numbered(List<T> shown, String number) {
        try {
            int index = Integer.parseInt(number) - 1;
            return shown == null || index < 0 || index >= shown.size()
                    ? Optional.empty()
                    : Optional.of(shown.get(index));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }
}
