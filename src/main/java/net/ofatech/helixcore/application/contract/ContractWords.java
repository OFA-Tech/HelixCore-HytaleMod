package net.ofatech.helixcore.application.contract;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.ContractsApi.Term;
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
    public String title(Contract contract, String groupId) {
        return kind(contract) + " with " + other(contract, groupId);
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
    public String kind(Contract contract) {
        return term(contract).map(Term::name).orElse(contract.offer().term());
    }

    /** The name of the other side. */
    public String other(Contract contract, String groupId) {
        return name(contract, contract.sideOf(groupId).orElseThrow().other());
    }

    /** Everything that was agreed, and what each side handed in. */
    public String terms(Contract contract) {
        Contract.Offer offer = contract.offer();
        String payer = name(contract, Side.PAYER);
        String doer = name(contract, Side.DOER);
        String within = " within " + days(offer.days()) + ".";
        StringBuilder text = new StringBuilder(
                switch (offer.term()) {
                    case Contract.NON_AGGRESSION ->
                        "Non-aggression between " + payer + " and " + doer + " for " + days(offer.days()) + ".";
                    case Contract.DELIVERY -> doer + " brings " + payer + " " + goods(offer) + within;
                    case Contract.HIRED_FIGHTERS ->
                        doer + " defeats " + offer.goal() + " member(s) of "
                                + groups.find(offer.targetGroupId())
                                        .map(Group::name)
                                        .orElse("a group that is no more")
                                + within;
                    default ->
                        term(contract).map(term -> term.text() + " ").orElse("") + payer + " and " + doer + within;
                });
        List<String> in = new ArrayList<>();
        for (Owed owed : offer.owed()) {
            String who = name(contract, owed.side());
            switch (owed.part()) {
                case PAYMENT -> text.append(' ').append(who).append(" pays ").append(items(owed.count(), owed));
                case DEPOSIT ->
                    text.append(' ').append(who).append(" leaves a deposit of ").append(items(owed.count(), owed));
                case GOODS -> {
                    // Named above.
                }
            }
            if (owed.part() != Part.GOODS) {
                text.append('.');
            }
            int handedIn = owed.count() - contract.missing(owed.side(), owed.part());
            if (contract.open() && handedIn > 0) {
                in.add(who + " " + items(handedIn, owed));
            }
        }
        if (!in.isEmpty()) {
            text.append(" Handed in so far: ").append(String.join(", ", in)).append('.');
        }
        return text.toString();
    }

    /** The ways around a contract that a group should know before it signs; empty if there are none. */
    public static String risks(Contract contract) {
        return contract.offer().term().equals(Contract.NON_AGGRESSION)
                ? " Know this first: a player can join a group, make it their main one and kill to break this on purpose,"
                        + " and a member who leaves their group before killing breaks nothing."
                : "";
    }

    /** What has to happen next, or how it ended. */
    public String status(Contract contract) {
        if (!contract.open()) {
            return contract.history().getLast().text() + ".";
        }
        List<String> lines = new ArrayList<>();
        for (Side side : Side.values()) {
            String who = name(contract, side);
            Optional<Owed> owed = owed(contract, side);
            if (owed.isPresent()) {
                lines.add(who + " still has to hand in "
                        + items(contract.missing(side, owed.get().part()), owed.get()) + ".");
            } else if (contract.state() == State.OFFERED
                    && !contract.parties().get(side).signed()) {
                lines.add(who + " still has to sign.");
            }
            if (contract.cancelAgreed().contains(side)) {
                lines.add(who + " wants to cancel it.");
            }
        }
        if (contract.state() == State.SIGNED) {
            if (contract.offer().term().equals(Contract.HIRED_FIGHTERS)) {
                lines.addFirst(contract.progress() + " of " + contract.offer().goal() + " defeated.");
            }
            long left = Math.max(0, contract.endsAt() - contracts.now());
            lines.add("Ends in " + days((left + DAY - 1) / DAY) + ".");
        } else if (contract.offer().term().equals(Contract.HIRED_FIGHTERS)) {
            lines.addFirst("0 of " + contract.offer().goal() + " defeated.");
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
    public String brokenByWar(String mine, String theirs) {
        List<Group> enemies = groups.groupsOf(groups.sideId(theirs));
        return contracts.of(mine).stream()
                .filter(contract -> contract.state() == State.SIGNED
                        && contract.offer().term().equals(Contract.NON_AGGRESSION)
                        && enemies.stream()
                                .anyMatch(enemy -> contract.sideOf(enemy.id()).isPresent()))
                .map(contract -> " It breaks your non-aggression contract with " + other(contract, mine)
                        + contract.offer().owed().stream()
                                .filter(owed -> contract.sideOf(mine)
                                        .filter(side -> side == owed.side())
                                        .isPresent())
                                .map(owed -> ", and your deposit of " + items(owed.count(), owed) + " goes to them")
                                .collect(Collectors.joining())
                        + ".")
                .collect(Collectors.joining());
    }

    /** How many stacks a player can collect now: for that group if they may, and their own. */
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

    private static String days(long days) {
        return days == 1 ? "1 day" : days + " days";
    }

    private static String name(Contract contract, Side side) {
        Party party = contract.parties().get(side);
        return party.name();
    }
}
