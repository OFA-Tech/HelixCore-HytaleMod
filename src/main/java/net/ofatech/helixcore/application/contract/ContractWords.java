package net.ofatech.helixcore.application.contract;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.ContractsApi.Term;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Owed;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Party;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.group.Group;

/** Says what a contract is and how it stands, the same way in commands, cards and toasts. */
public final class ContractWords {

    private static final long DAY = 86_400;

    /** How many ended contracts players see; the API has them all. */
    private static final int ENDED_SHOWN = 5;

    private final ContractService contracts;
    private final GroupService groups;

    public ContractWords(ContractService contracts, GroupService groups) {
        this.contracts = contracts;
        this.groups = groups;
    }

    /** A group's open contracts, then the last few that ended, the newest first. */
    public List<Contract> shown(String groupId) {
        List<Contract> all = contracts.of(groupId);
        return Stream.concat(
                        all.stream().filter(Contract::open),
                        all.stream().filter(contract -> !contract.open()).limit(ENDED_SHOWN))
                .toList();
    }

    /** Such as "Delivery with Bo Clan", for the group that reads it. */
    public String title(PlayerId reader, Contract contract, String groupId) {
        return Refusals.said(
                reader,
                Text.key("helixcore.contract.title", "{kind} with {name}")
                        .with("kind", kind(reader, contract), "name", other(contract, groupId)));
    }

    /** What a confirmation is about: when this differs, it is shown and asked again. No clocks in it. */
    public static String stakes(Contract contract) {
        StringBuilder stakes = new StringBuilder(contract.id()).append(' ').append(contract.state());
        for (Side side : Side.values()) {
            stakes.append(' ')
                    .append(contract.parties().get(side).signed())
                    .append(' ')
                    .append(contract.cancelAgreed().contains(side));
        }
        return stakes.append(' ').append(contract.held()).toString();
    }

    /** Such as "Delivery". */
    public String kind(PlayerId reader, Contract contract) {
        return switch (contract.offer().term()) {
            case Contract.NON_AGGRESSION ->
                Refusals.said(reader, Text.key("helixcore.contract.non_aggression", "Non-aggression"));
            case Contract.DELIVERY -> Refusals.said(reader, Text.key("helixcore.contract.delivery", "Delivery"));
            case Contract.HIRED_FIGHTERS ->
                Refusals.said(reader, Text.key("helixcore.contract.hired", "Hired fighters"));
            default -> term(contract).map(Term::name).orElse(contract.offer().term());
        };
    }

    /** The name of the other side. */
    public String other(Contract contract, String groupId) {
        return name(contract, contract.sideOf(groupId).orElseThrow().other());
    }

    /** Everything that was agreed, and what each side handed in. */
    public String terms(PlayerId reader, Contract contract) {
        Contract.Offer offer = contract.offer();
        String payer = name(contract, Side.PAYER);
        String doer = name(contract, Side.DOER);
        String within = days(reader, offer.days());
        StringBuilder text = new StringBuilder(
                switch (offer.term()) {
                    case Contract.NON_AGGRESSION ->
                        Refusals.said(
                                reader,
                                Text.key(
                                                "helixcore.contract.terms_peace",
                                                "Non-aggression between {payer} and {doer} for {time}.")
                                        .with("payer", payer, "doer", doer, "time", within));
                    case Contract.DELIVERY ->
                        Refusals.said(
                                reader,
                                Text.key(
                                                "helixcore.contract.terms_delivery",
                                                "{doer} brings {payer} {goods} within {time}.")
                                        .with("doer", doer, "payer", payer, "goods", goods(offer), "time", within));
                    case Contract.HIRED_FIGHTERS ->
                        Refusals.said(
                                reader,
                                Text.key(
                                                "helixcore.contract.terms_hired",
                                                "{doer} defeats {number} member(s) of {group} within {time}.")
                                        .with(
                                                "doer",
                                                doer,
                                                "number",
                                                offer.goal(),
                                                "group",
                                                groups.find(offer.targetGroupId())
                                                        .map(Group::name)
                                                        .orElseGet(() -> Refusals.said(
                                                                reader,
                                                                Text.key(
                                                                        "helixcore.contract.gone_group",
                                                                        "a group that is no more"))),
                                                "time",
                                                within));
                    default ->
                        term(contract).map(term -> term.text() + " ").orElse("")
                                + Refusals.said(
                                        reader,
                                        Text.key("helixcore.contract.terms_other", "{payer} and {doer} within {time}.")
                                                .with("payer", payer, "doer", doer, "time", within));
                });
        List<String> in = new ArrayList<>();
        for (Owed owed : offer.owed()) {
            String who = name(contract, owed.side());
            switch (owed.part()) {
                case PAYMENT ->
                    text.append(' ')
                            .append(Refusals.said(
                                    reader,
                                    Text.key("helixcore.contract.pays", "{name} pays {items}.")
                                            .with("name", who, "items", items(owed.count(), owed))));
                case DEPOSIT ->
                    text.append(' ')
                            .append(Refusals.said(
                                    reader,
                                    Text.key("helixcore.contract.deposit", "{name} leaves a deposit of {items}.")
                                            .with("name", who, "items", items(owed.count(), owed))));
                case GOODS -> {}
            }
            int handedIn = owed.count() - contract.missing(owed.side(), owed.part());
            if (contract.open() && handedIn > 0) {
                in.add(who + " " + items(handedIn, owed));
            }
        }
        if (!in.isEmpty()) {
            text.append(' ')
                    .append(Refusals.said(
                            reader,
                            Text.key("helixcore.contract.handed_in", "Handed in so far: {list}.")
                                    .with("list", String.join(", ", in))));
        }
        return text.toString();
    }

    /** The ways around a contract that a group should know before it signs; empty if there are none. */
    public static String risks(PlayerId reader, Contract contract) {
        return contract.offer().term().equals(Contract.NON_AGGRESSION)
                ? " "
                        + Refusals.said(
                                reader,
                                Text.key(
                                        "helixcore.contract.risks",
                                        "Know this first: a player can join a group, make it their main one and kill to break this on purpose, and a member who leaves their group before killing breaks nothing."))
                : "";
    }

    /** What has to happen next, or how it ended. */
    public String status(PlayerId reader, Contract contract) {
        if (!contract.open()) {
            return contract.history().getLast().text() + ".";
        }
        List<String> lines = new ArrayList<>();
        for (Side side : Side.values()) {
            String who = name(contract, side);
            Optional<Owed> owed = owed(contract, side);
            if (owed.isPresent()) {
                lines.add(Refusals.said(
                        reader,
                        Text.key("helixcore.contract.must_hand_in", "{name} still has to hand in {items}.")
                                .with(
                                        "name",
                                        who,
                                        "items",
                                        items(contract.missing(side, owed.get().part()), owed.get()))));
            } else if (contract.state() == State.OFFERED
                    && !contract.parties().get(side).signed()) {
                lines.add(Refusals.said(
                        reader,
                        Text.key("helixcore.contract.must_sign", "{name} still has to sign.")
                                .with("name", who)));
            }
            if (contract.cancelAgreed().contains(side)) {
                lines.add(Refusals.said(
                        reader,
                        Text.key("helixcore.contract.wants_cancel", "{name} wants to cancel it.")
                                .with("name", who)));
            }
        }
        boolean hired = contract.offer().term().equals(Contract.HIRED_FIGHTERS);
        if (hired) {
            int done = contract.state() == State.SIGNED ? contract.progress() : 0;
            lines.addFirst(Refusals.said(
                    reader,
                    Text.key("helixcore.contract.defeated", "{done} of {goal} defeated.")
                            .with("done", done, "goal", contract.offer().goal())));
        }
        if (contract.state() == State.SIGNED) {
            long left = Math.max(0, contract.endsAt() - contracts.now());
            lines.add(Refusals.said(
                    reader,
                    Text.key("helixcore.contract.ends_in", "Ends in {time}.")
                            .with("time", days(reader, (left + DAY - 1) / DAY))));
        }
        return String.join(" ", lines);
    }

    /** What a side has to hand in now: payment or deposit before the signing, goods after it. */
    public static Optional<Owed> owed(Contract contract, Side side) {
        return contract.offer().owed().stream()
                .filter(one -> one.side() == side
                        && (one.part() == Part.GOODS) == (contract.state() == State.SIGNED)
                        && contract.missing(side, one.part()) > 0)
                .findFirst();
    }

    /** Whether a side can sign it now. Nothing can be handed in any more then, so what it reads is what it signs. */
    public static boolean signable(Contract contract, Side side) {
        return contract.state() == State.OFFERED
                && !contract.parties().get(side).signed()
                && contract.paidUp(side)
                && contract.paidUp(side.other());
    }

    /** What a war between two groups would break. */
    public String brokenByWar(PlayerId reader, String mine, String theirs) {
        List<Group> enemies = groups.groupsOf(groups.sideId(theirs));
        return contracts.of(mine).stream()
                .filter(contract -> contract.state() == State.SIGNED
                        && contract.offer().term().equals(Contract.NON_AGGRESSION)
                        && enemies.stream()
                                .anyMatch(enemy -> contract.sideOf(enemy.id()).isPresent()))
                .map(contract -> " "
                        + Refusals.said(
                                reader,
                                Text.key(
                                                "helixcore.news.breaks",
                                                "It breaks your non-aggression contract with {name}{deposit}.")
                                        .with(
                                                "name",
                                                other(contract, mine),
                                                "deposit",
                                                contract.offer().owed().stream()
                                                        .filter(owed -> contract.sideOf(mine)
                                                                .filter(side -> side == owed.side())
                                                                .isPresent())
                                                        .map(owed -> Refusals.said(
                                                                reader,
                                                                Text.key(
                                                                                "helixcore.news.lose_deposit",
                                                                                ", and your deposit of {items} goes to them")
                                                                        .with("items", items(owed.count(), owed))))
                                                        .collect(Collectors.joining()))))
                .collect(Collectors.joining());
    }

    public int waiting(PlayerId player, String groupId) {
        int own = waitingIn(SavedContracts.ofPlayer(player.value()));
        return groups.may(player, groupId, Group.Permission.CONTRACTS) ? own + waitingFor(groupId) : own;
    }

    int waitingFor(String groupId) {
        return waitingIn(SavedContracts.ofGroup(groupId));
    }

    private int waitingIn(String list) {
        return contracts.collections().getOrDefault(list, List.of()).size();
    }

    private Optional<Term> term(Contract contract) {
        return contracts.terms().stream()
                .filter(term -> term.id().equalsIgnoreCase(contract.offer().term()))
                .findFirst();
    }

    private static String goods(Contract.Offer offer) {
        return offer.owed().stream()
                .filter(owed -> owed.part() == Part.GOODS)
                .map(owed -> items(owed.count(), owed))
                .collect(Collectors.joining());
    }

    private static String items(int count, Owed owed) {
        return count + " " + owed.itemId();
    }

    private static String days(PlayerId reader, long days) {
        return days == 1
                ? Refusals.said(reader, Text.key("helixcore.contract.one_day", "1 day"))
                : Refusals.said(
                        reader,
                        Text.key("helixcore.contract.days", "{number} days").with("number", days));
    }

    private static String name(Contract contract, Side side) {
        Party party = contract.parties().get(side);
        return party.name();
    }
}
