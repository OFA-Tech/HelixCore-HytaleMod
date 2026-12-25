package net.ofatech.helixcore.application.contract;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.group.DiplomacyCommands;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Owed;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.group.Group;

/**
 * What the contract commands and the buttons of the Group tab do, for the group the player selected.
 *
 * <p>An offer goes to the other player's main group, unless another of theirs is named. A number means the contract
 * the player was last shown under it.
 */
public final class ContractCommands {

    private static final long CONFIRM_SECONDS = 30;

    private static final Text DAYS = Text.key("helixcore.command.contract_days", "The days must be a whole number.");
    private static final Text COUNT =
            Text.key("helixcore.command.contract_members", "The members to defeat must be a whole number.");

    private static final class Badly extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final transient Text said;

        private Badly(Text said) {
            super(said.fallbackText());
            this.said = said;
        }
    }

    private record Shown(String groupId, List<String> contractIds) {}

    /** A contract somebody read and has not signed yet, and until which second they can. */
    private record Asked(String stakes, long until) {}

    private final ContractService contracts;
    private final GroupService groups;
    private final DiplomacyCommands diplomacy;
    private final ContractWords words;
    private final Predicate<String> isItem;
    private final BiConsumer<PlayerId, String> later;
    private final Clock clock;
    private final Map<PlayerId, Shown> shown = new ConcurrentHashMap<>();
    private final Map<PlayerId, Asked> asked = new ConcurrentHashMap<>();

    /**
     * @param isItem whether the game has an item of that id
     * @param later tells a player how something ended that took a moment
     */
    public ContractCommands(
            ContractService contracts,
            GroupService groups,
            DiplomacyCommands diplomacy,
            ContractWords words,
            Predicate<String> isItem,
            BiConsumer<PlayerId, String> later,
            Clock clock) {
        this.contracts = contracts;
        this.groups = groups;
        this.diplomacy = diplomacy;
        this.words = words;
        this.isItem = isItem;
        this.later = later;
        this.clock = clock;
    }

    /**
     * Offers non-aggression.
     *
     * @param deposit what the player's group leaves, as {@code ITEM:COUNT}; blank for nothing
     * @param theirs what the other group leaves, written the same way
     * @param named the name of the other player's group; blank for their main one
     */
    public String peace(
            PlayerId player,
            PlayerId other,
            String otherName,
            String days,
            String deposit,
            String theirs,
            String named) {
        return offer(player, other, otherName, named, () -> {
            List<Owed> owed = new ArrayList<>();
            owe(owed, Side.PAYER, Part.DEPOSIT, deposit);
            owe(owed, Side.DOER, Part.DEPOSIT, theirs);
            return new Contract.Offer(Contract.NON_AGGRESSION, Side.PAYER, owed, "", 0, whole(days, DAYS));
        });
    }

    /** Asks the other group to bring goods for a payment; {@code deposit} is what that group leaves. */
    public String delivery(
            PlayerId player,
            PlayerId other,
            String otherName,
            String goods,
            String payment,
            String days,
            String deposit,
            String named) {
        return offer(player, other, otherName, named, () -> {
            List<Owed> owed = new ArrayList<>();
            owe(owed, Side.PAYER, Part.PAYMENT, payment);
            owe(owed, Side.DOER, Part.DEPOSIT, deposit);
            owe(owed, Side.DOER, Part.GOODS, goods);
            return new Contract.Offer(Contract.DELIVERY, Side.PAYER, owed, "", 0, whole(days, DAYS));
        });
    }

    /** Hires the other group against the main group of a third player; {@code deposit} is what the fighters leave. */
    public String fighters(
            PlayerId player,
            PlayerId other,
            String otherName,
            PlayerId target,
            String targetName,
            String count,
            String payment,
            String days,
            String deposit,
            String named) {
        return diplomacy.withTarget(
                player,
                target,
                targetName,
                "",
                foes -> offer(player, other, otherName, named, () -> {
                    List<Owed> owed = new ArrayList<>();
                    owe(owed, Side.PAYER, Part.PAYMENT, payment);
                    owe(owed, Side.DOER, Part.DEPOSIT, deposit);
                    return new Contract.Offer(
                            Contract.HIRED_FIGHTERS,
                            Side.PAYER,
                            owed,
                            foes.id(),
                            whole(count, COUNT),
                            whole(days, DAYS));
                }));
    }

    private String offer(
            PlayerId player, PlayerId other, String otherName, String named, Supplier<Contract.Offer> written) {
        Contract.Offer offer;
        try {
            offer = written.get();
        } catch (Badly e) {
            return Refusals.said(player, e.said);
        } catch (DomainException e) {
            return e.getMessage();
        }
        return diplomacy.withTarget(
                player,
                other,
                otherName,
                named,
                theirs -> said(
                        player,
                        contracts.offer(player, groups.selectedId(player), theirs.id(), offer),
                        made -> Refusals.said(
                                player,
                                Text.key(
                                                "helixcore.command.contract_offered",
                                                "Offered: {terms} {status} Go on in the Group tab.")
                                        .with(
                                                "terms",
                                                words.terms(player, made),
                                                "status",
                                                words.status(player, made)))));
    }

    // A deposit may be left out; the terms refuse a missing payment or goods themselves.
    private void owe(List<Owed> owed, Side side, Part part, String text) {
        if (text.isBlank()) {
            return;
        }
        int colon = text.lastIndexOf(':');
        if (colon < 1) {
            throw new Badly(
                    Text.key("helixcore.command.contract_how_many", "Write the item and how many, such as {item}:1.")
                            .with("item", text));
        }
        String item = text.substring(0, colon);
        int count;
        try {
            count = Integer.parseInt(text.substring(colon + 1));
        } catch (NumberFormatException e) {
            count = 0;
        }
        if (count < 1) {
            throw new Badly(Text.key(
                            "helixcore.command.contract_count",
                            "{item} needs a whole number of at least 1 after the colon.")
                    .with("item", text));
        }
        if (!isItem.test(item)) {
            throw new Badly(Text.key("helixcore.command.contract_no_item", "The game has no item {item}.")
                    .with("item", item));
        }
        owed.add(new Owed(side, part, item, count));
    }

    private static int whole(String text, Text what) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new Badly(what);
        }
    }

    /** Numbers the contracts of the selected group, for the commands that take a number. */
    public String list(PlayerId player) {
        Optional<Group> group = groups.selected(player);
        if (group.isEmpty()) {
            shown.remove(player);
            return Refusals.said(player, Text.key("helixcore.command.no_group", "You are in no group."));
        }
        String mine = group.get().id();
        List<Contract> all = words.shown(mine);
        shown.put(player, new Shown(mine, all.stream().map(Contract::id).toList()));
        List<String> lines = new ArrayList<>();
        for (Contract contract : all) {
            lines.add((lines.size() + 1) + ". " + words.title(player, contract, mine) + ": "
                    + words.terms(player, contract) + " " + words.status(player, contract));
        }
        if (lines.isEmpty()) {
            lines.add(Refusals.said(
                    player,
                    Text.key("helixcore.command.no_contracts", "{name} has no contracts.")
                            .with("name", group.get().name())));
        }
        int waiting = words.waiting(player, mine);
        if (waiting > 0) {
            lines.add(Refusals.said(
                    player,
                    Text.key(
                                    "helixcore.command.contract_waiting",
                                    "{stacks} to collect: press Collect on the Group tab.")
                            .with("stacks", stacks(player, waiting))));
        }
        return String.join("\n", lines);
    }

    /** Shows the whole contract; asked again within 30 seconds, signs it. */
    public String sign(PlayerId player, String number) {
        return numbered(player, number, (groupId, id) -> {
            Asked before = asked.remove(player);
            Optional<Contract> contract = contracts.find(id);
            Optional<Side> side = contract.flatMap(one -> one.sideOf(groupId));
            if (side.isEmpty() || !groups.may(player, groupId, Group.Permission.CONTRACTS)) {
                return sign(player, groupId, id);
            }
            Contract read = contract.get();
            if (read.state() == State.OFFERED && read.parties().get(side.get()).signed()) {
                return Refusals.said(
                                player, Text.key("helixcore.command.signed_already", "Your group signed it already."))
                        + " " + words.status(player, read);
            }
            if (read.state() == State.OFFERED && !ContractWords.signable(read, side.get())) {
                return words.terms(player, read) + " " + words.status(player, read);
            }
            if (read.state() != State.OFFERED
                    || before != null
                            && before.stakes().equals(ContractWords.stakes(read))
                            && now() <= before.until()) {
                return sign(player, groupId, id);
            }
            asked.put(player, new Asked(ContractWords.stakes(read), now() + CONFIRM_SECONDS));
            return words.terms(player, read) + ContractWords.risks(player, read) + " "
                    + Refusals.said(
                            player,
                            Text.key(
                                            "helixcore.command.sign_again",
                                            "Use the command again within {seconds} seconds to sign it.")
                                    .with("seconds", CONFIRM_SECONDS));
        });
    }

    /** Signs at once, for a button that showed the contract and asked twice. */
    public String sign(PlayerId player, String groupId, String contractId) {
        return said(
                player,
                contracts.sign(player, groupId, contractId),
                signed -> (signed.state() == State.SIGNED
                                ? Refusals.said(
                                        player,
                                        Text.key(
                                                "helixcore.command.both_signed",
                                                "Both groups signed: it counts from now on."))
                                : Refusals.said(player, Text.key("helixcore.command.signed", "Signed.")))
                        + " " + words.status(player, signed));
    }

    /** Takes back or turns down an offer. */
    public String withdraw(PlayerId player, String number) {
        return numbered(player, number, (groupId, id) -> withdraw(player, groupId, id));
    }

    public String withdraw(PlayerId player, String groupId, String contractId) {
        return said(
                player, contracts.withdraw(player, groupId, contractId), contract -> words.status(player, contract));
    }

    /** Asks to cancel a signed contract, or agrees to it. */
    public String cancel(PlayerId player, String number) {
        return numbered(player, number, (groupId, id) -> cancel(player, groupId, id));
    }

    public String cancel(PlayerId player, String groupId, String contractId) {
        return said(
                player,
                contracts.cancel(player, groupId, contractId),
                contract -> contract.open()
                        ? Refusals.said(
                                player,
                                Text.key("helixcore.command.cancel_once", "It is cancelled once {name} wants that too.")
                                        .with("name", words.other(contract, groupId)))
                        : words.status(player, contract));
    }

    /** Hands in the stack in the player's hand. */
    public String handIn(PlayerId player, String number) {
        return numbered(player, number, (groupId, id) -> handIn(player, groupId, id));
    }

    public String handIn(PlayerId player, String groupId, String contractId) {
        return soon(
                player,
                contracts
                        .handIn(player, groupId, contractId)
                        .thenApply(result -> said(
                                player,
                                result,
                                contract -> Refusals.said(player, Text.key("helixcore.command.handed_in", "Handed in."))
                                        + " " + words.status(player, contract))));
    }

    /** Collects for the selected group, then what was left for the player. */
    public String collect(PlayerId player) {
        String groupId = groups.selectedId(player);
        boolean may = groups.may(player, groupId, Group.Permission.CONTRACTS);
        if (words.waiting(player, groupId) == 0) {
            return !may && words.waitingFor(groupId) > 0
                    ? Refusals.said(
                            player,
                            Text.key(
                                    "helixcore.command.may_not_collect",
                                    "You may not collect what waits for your group."))
                    : Refusals.said(
                            player,
                            Text.key("helixcore.command.nothing_waiting", "Nothing is waiting to be collected."));
        }
        CompletableFuture<Integer> forGroup = may && words.waitingFor(groupId) > 0
                ? collected(player, groupId)
                : CompletableFuture.completedFuture(0);
        return soon(
                player,
                forGroup.thenCompose(first -> collected(player, "").thenApply(own -> first + own))
                        .thenApply(got -> collectedText(player, got, words.waiting(player, groupId))));
    }

    private CompletableFuture<Integer> collected(PlayerId player, String groupId) {
        return contracts.collect(player, groupId).thenApply(got -> got.isSuccess() ? got.value() : 0);
    }

    private static String collectedText(PlayerId player, int got, int left) {
        if (got == 0) {
            return Refusals.said(
                    player,
                    Text.key(
                            "helixcore.command.got_nothing",
                            "You got nothing: your bag is full, or an earlier move of yours is not finished."));
        }
        return Refusals.said(
                        player,
                        Text.key("helixcore.command.got", "You got {stacks}.").with("stacks", stacks(player, got)))
                + (left == 0
                        ? ""
                        : " "
                                + Refusals.said(
                                        player,
                                        Text.key(
                                                        "helixcore.command.more_waiting",
                                                        "{count} more: make room in your bag first.")
                                                .with("count", left)));
    }

    private static String stacks(PlayerId player, int count) {
        return count == 1
                ? Refusals.said(player, Text.key("helixcore.command.one_stack", "1 stack"))
                : Refusals.said(
                        player,
                        Text.key("helixcore.command.stacks", "{count} stacks").with("count", count));
    }

    private String soon(PlayerId player, CompletableFuture<String> answer) {
        CompletableFuture<String> safe = answer.exceptionally(problem -> Refusals.said(
                player,
                Text.key(
                        "helixcore.command.contract_failed",
                        "That did not work. Look at your contracts on the Group tab before you try it again.")));
        if (safe.isDone()) {
            return safe.join();
        }
        safe.thenAccept(text -> later.accept(player, text));
        return Refusals.said(
                player, Text.key("helixcore.command.on_its_way", "It is on its way. The answer follows in chat."));
    }

    // Does it with the group and the contract the player was shown under that number.
    private String numbered(PlayerId player, String number, BiFunction<String, String, String> does) {
        Shown list = shown.getOrDefault(player, new Shown("", List.of()));
        int index;
        try {
            index = Integer.parseInt(number) - 1;
        } catch (NumberFormatException e) {
            index = -1;
        }
        return index < 0 || index >= list.contractIds().size()
                ? Refusals.said(
                        player,
                        Text.key(
                                        "helixcore.command.no_contract",
                                        "There is no contract {number} in the list you were shown. Look at the list again.")
                                .with("number", number))
                : does.apply(list.groupId(), list.contractIds().get(index));
    }

    private static String said(PlayerId player, Result<Contract> result, Function<Contract, String> success) {
        return result.isSuccess() ? success.apply(result.value()) : Refusals.said(player, result.error());
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }
}
