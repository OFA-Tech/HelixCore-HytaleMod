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
import net.ofatech.controlcore.domain.model.text.Text;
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
    public static String warning(PlayerId reader) {
        return Refusals.said(
                reader,
                Text.key(
                        "helixcore.contract.wrong_answer",
                        "A wrong answer loses or doubles the items. Waiting until the player joins gives the answer."));
    }

    private static final long CONFIRM_SECONDS = 30;
    // Nobody is online with this id, so the log reads the English.
    private static final PlayerId LOG = PlayerId.of(new UUID(0, 0));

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
            lines.add((lines.size() + 1) + ". " + about(admin, contract));
        }
        return lines.isEmpty()
                ? Refusals.said(admin, Text.key("helixcore.admin.no_contracts", "There are no open contracts."))
                : String.join("\n", lines);
    }

    /** What was agreed and how it stands. */
    public String about(PlayerId reader, Contract contract) {
        return words.terms(reader, contract) + " " + words.status(reader, contract);
    }

    /** Such as "Delivery". */
    public String kind(PlayerId reader, Contract contract) {
        return words.kind(reader, contract);
    }

    public String end(PlayerId admin, String number) {
        return numbered(shownContracts.get(admin), number)
                .map(id -> cancel(admin, id))
                .orElseGet(() -> Refusals.said(
                        admin,
                        Text.key(
                                        "helixcore.admin.no_contract_number",
                                        "There is no contract {number} in the list you were shown. Look at the list again.")
                                .with("number", number)));
    }

    /** Cancels a contract by its id. */
    public String cancel(PlayerId admin, String contractId) {
        Result<Contract> ended = contracts.cancelByAdmin(contractId);
        return ended.isSuccess() ? words.status(admin, ended.value()) : Refusals.said(admin, ended.error());
    }

    /** Lists every unfinished item move with a number, for {@link #settle(PlayerId, String, String)}. */
    public String moves(PlayerId admin) {
        List<UnfinishedMove> all = contracts.unfinishedMoves();
        shownMoves.put(admin, all.stream().map(one -> one.move().number()).toList());
        List<String> lines = new ArrayList<>();
        for (UnfinishedMove one : all) {
            lines.add((lines.size() + 1) + ". " + items(admin, one.move()) + ". " + what(admin, one));
        }
        return lines.isEmpty()
                ? Refusals.said(admin, Text.key("helixcore.admin.no_moves", "There are no unfinished item moves."))
                : String.join("\n", lines);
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
            return Refusals.said(
                    admin,
                    Text.key(
                                    "helixcore.admin.no_move_number",
                                    "There is no move {number} in the list you were shown. Look at the list again.")
                            .with("number", number));
        }
        boolean moved = answer.equals("moved");
        if (!moved && !answer.equals("not-moved")) {
            return Refusals.said(admin, Text.key("helixcore.admin.answer_words", "The answer is moved or not-moved."));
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
        return items(admin, may.value().move()) + ". " + what(admin, may.value())
                + (may.value().seen() == Seen.UNKNOWN ? " " + warning(admin) : "")
                + " "
                + Refusals.said(
                        admin,
                        Text.key(
                                        "helixcore.admin.settle_again",
                                        "Use the command again within {seconds} seconds to settle it as {answer}.")
                                .with("seconds", CONFIRM_SECONDS, "answer", answer));
    }

    /** Settles at once, for a button that asked twice. */
    public String settle(PlayerId admin, long move, boolean moved) {
        String by = names.apply(admin.value());
        Result<ItemMove> settled = contracts.settle(move, moved, by);
        if (!settled.isSuccess()) {
            return Refusals.said(admin, settled.error());
        }
        log.accept(by + " settled item move " + move + " as " + (moved ? "moved" : "not moved") + ": "
                + items(LOG, settled.value()));
        String answer = moved
                ? Refusals.said(admin, Text.key("helixcore.admin.moved", "moved"))
                : Refusals.said(admin, Text.key("helixcore.admin.not_moved", "not moved"));
        return Refusals.said(
                admin,
                Text.key("helixcore.admin.settled_as", "Settled as {answer}: {items}.")
                        .with("answer", answer, "items", items(admin, settled.value())));
    }

    /** Such as "10 Gold of Ana". */
    public String items(PlayerId reader, ItemMove move) {
        return Refusals.said(
                reader,
                Text.key("helixcore.contract.move_items", "{items} of {name}")
                        .with("items", move.count() + " " + move.item().itemId(), "name", names.apply(move.player())));
    }

    /** Where the items were going, and what the player's file says about it. */
    public String what(PlayerId reader, UnfinishedMove one) {
        ItemMove move = one.move();
        boolean in = move.way() == Way.IN;
        String where = move.creature() != null
                ? Refusals.said(
                        reader,
                        (in
                                        ? Text.key("helixcore.contract.gear_given", "Given to a creature {ago}: ")
                                        : Text.key(
                                                "helixcore.contract.gear_taken", "Taken back from a creature {ago}: "))
                                .with("ago", ago(reader, now() - move.at())))
                : in
                        ? Refusals.said(
                                reader,
                                Text.key("helixcore.contract.handed_for", "Handed in for {name} {ago}: ")
                                        .with("name", owner(reader, move), "ago", ago(reader, now() - move.at())))
                        : Refusals.said(
                                reader,
                                Text.key(
                                                "helixcore.contract.collected_from",
                                                "Collected from the list of {name} {ago}: ")
                                        .with("name", owner(reader, move), "ago", ago(reader, now() - move.at())));
        return where
                + switch (one.seen()) {
                    case RUNNING ->
                        stuck(one)
                                ? Refusals.said(
                                        reader,
                                        Text.key(
                                                "helixcore.contract.move_stuck",
                                                "stuck: the server has not answered. Nothing decides it by itself; after a restart the player's file answers it."))
                                : Refusals.said(
                                        reader,
                                        Text.key(
                                                "helixcore.contract.move_running",
                                                "still going on, it ends by itself."));
                    case UNSAVED ->
                        stuck(one)
                                ? Refusals.said(
                                        reader,
                                        Text.key(
                                                "helixcore.contract.save_stuck",
                                                "stuck: saving the player has not worked. It is tried again; nothing else decides it."))
                                : Refusals.said(
                                        reader,
                                        Text.key(
                                                "helixcore.contract.save_running",
                                                "the player is still being saved, it ends by itself."));
                    case MOVED ->
                        in
                                ? Refusals.said(
                                        reader,
                                        Text.key(
                                                "helixcore.contract.moved_in",
                                                "the player's file shows that the items left the bag."))
                                : Refusals.said(
                                        reader,
                                        Text.key(
                                                "helixcore.contract.moved_out",
                                                "the player's file shows that the items arrived in the bag."));
                    case NOT_MOVED ->
                        in
                                ? Refusals.said(
                                        reader,
                                        Text.key(
                                                "helixcore.contract.stayed_in",
                                                "the player's file shows that the items are still in the bag."))
                                : Refusals.said(
                                        reader,
                                        Text.key(
                                                "helixcore.contract.never_in",
                                                "the player's file shows that the items never reached the bag."));
                    case UNKNOWN ->
                        Refusals.said(
                                reader,
                                Text.key(
                                        "helixcore.contract.unknown_move", "it is not known whether the items moved."));
                };
    }

    /** A line about saved entries that could not be read; empty when there are none. */
    public String damaged(PlayerId reader) {
        int count = contracts.damaged();
        String lost = contracts.setAside();
        if (count == 0) {
            return lost;
        }
        return (lost.isEmpty() ? "" : lost + " ")
                + Refusals.said(
                        reader,
                        Text.key(
                                        "helixcore.contract.unreadable_entries",
                                        "Entries in contracts.json that could not be read: {number}. They stay in the file and nothing uses them until someone repairs them. A deal that should stop a faction's war or a group joining one may be among them.")
                                .with("number", count));
    }

    /** Whether a move has waited too long for the server's answer or for its player to be saved. */
    public boolean stuck(UnfinishedMove one) {
        return (one.seen() == ItemMove.Seen.RUNNING || one.seen() == ItemMove.Seen.UNSAVED)
                && now() - one.move().at() >= ItemTransfers.STUCK_AFTER;
    }

    /** Names every move the last run of the server left behind in the log. */
    public void logUnfinished() {
        for (UnfinishedMove one : contracts.unfinishedMoves()) {
            log.accept("An item move is not finished: " + items(LOG, one.move()) + ". " + what(LOG, one)
                    + " Admins settle it with /hx-item-moves.");
        }
    }

    private static String ago(PlayerId reader, long seconds) {
        long minutes = seconds / 60;
        return minutes < 2
                ? Refusals.said(reader, Text.key("helixcore.admin.just_now", "just now"))
                : minutes < 120
                        ? Refusals.said(
                                reader,
                                Text.key("helixcore.admin.minutes_ago", "{number} minutes ago")
                                        .with("number", minutes))
                        : Refusals.said(
                                reader,
                                Text.key("helixcore.admin.hours_ago", "{number} hours ago")
                                        .with("number", minutes / 60));
    }

    // A group with items on their way keeps its contracts, so its name is in one of them.
    private String owner(PlayerId reader, ItemMove move) {
        return contracts.all().stream()
                .flatMap(contract -> contract.parties().values().stream())
                .filter(party -> SavedContracts.ofGroup(party.groupId()).equals(move.owner()))
                .map(Contract.Party::name)
                .findFirst()
                .orElseGet(() -> Refusals.said(reader, Text.key("helixcore.admin.the_player", "the player")));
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
