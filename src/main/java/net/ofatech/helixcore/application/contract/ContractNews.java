package net.ofatech.helixcore.application.contract;

import java.util.function.BiFunction;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.ContractsApi;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.RelationNews;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Party;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.group.Group;

/** Tells the members who may sign contracts, and are online, what happens to those of their group. */
public final class ContractNews {

    private final ContractService contracts;
    private final GroupService groups;
    private final ContractWords words;
    private final RelationNews.Teller teller;

    /**
     * @param teller shows a player a short message, and does nothing for one who is not online
     */
    public ContractNews(
            ContractService contracts, GroupService groups, ContractWords words, RelationNews.Teller teller) {
        this.contracts = contracts;
        this.groups = groups;
        this.words = words;
        this.teller = teller;
    }

    /** Tells both sides; a group that hired fighters are sent against is not told. */
    public void changed(ContractsApi.Change change) {
        Contract contract = change.contract();
        String last = contract.history().getLast().text() + ".";
        switch (change.step()) {
            case OFFERED -> {
                Side by = contract.offer().offeredBy();
                tell(
                        contract.parties().get(by.other()),
                        (member, group) -> Refusals.said(
                                member,
                                Text.key("helixcore.news.offers", "{name} offers: {terms}")
                                        .with(
                                                "name",
                                                words.other(contract, group),
                                                "terms",
                                                words.terms(member, contract))));
            }
            // Handing something in is not in the history.
            case CHANGED -> {
                // An ended one only changes when an admin settles an item move; its end was told already.
                if (contract.open()) {
                    both(contract, member -> contract.history().size() == 1 ? words.status(member, contract) : last);
                }
            }
            case SIGNED ->
                both(
                        contract,
                        member -> Refusals.said(
                                member,
                                Text.key(
                                        "helixcore.news.both_signed",
                                        "Both groups signed it. It counts from now on.")));
            case PROGRESS -> {
                // Too often for a toast; the Group tab shows it.
            }
            case ENDED -> {
                for (Party party : contract.parties().values()) {
                    boolean waits = words.waitingFor(party.groupId()) > 0;
                    tell(
                            party,
                            (member, group) -> words.title(member, contract, group)
                                    + ": "
                                    + last
                                    + (waits ? " " + collect(member) : ""));
                    PlayerId owner = PlayerId.of(party.owner());
                    if (groups.gone(party.groupId()) && words.waiting(owner, "") > 0) {
                        teller.tell(owner, title(owner), collect(owner));
                    }
                }
            }
        }
    }

    private void both(Contract contract, Function<PlayerId, String> text) {
        contract.parties()
                .values()
                .forEach(party -> tell(
                        party, (member, group) -> words.title(member, contract, group) + ": " + text.apply(member)));
    }

    private void tell(Party party, BiFunction<PlayerId, String, String> text) {
        groups.onlineIn(party.groupId()).stream()
                .map(PlayerId::of)
                .filter(member -> groups.may(member, party.groupId(), Group.Permission.CONTRACTS))
                .forEach(member -> teller.tell(member, title(member), text.apply(member, party.groupId())));
    }

    /** Tells a player who joined the server where items wait for them. */
    public void joined(PlayerId player) {
        for (Group group : groups.all(player)) {
            if (groups.may(player, group.id(), Group.Permission.CONTRACTS) && words.waitingFor(group.id()) > 0) {
                teller.tell(
                        player,
                        title(player),
                        Refusals.said(
                                player,
                                Text.key("helixcore.news.for_group", "For {name}: {news}")
                                        .with("name", group.name(), "news", collect(player))));
            }
        }
        if (words.waiting(player, "") > 0) {
            teller.tell(player, title(player), collect(player));
        }
    }

    private static String title(PlayerId reader) {
        return Refusals.said(reader, Text.key("helixcore.news.contract", "Contract"));
    }

    private static String collect(PlayerId reader) {
        return Refusals.said(
                reader, Text.key("helixcore.news.collect", "Items are waiting: collect them on the Group tab."));
    }
}
