package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.MemoryGroupStore;
import net.ofatech.helixcore.application.hud.HubSession.Card;
import net.ofatech.helixcore.application.hud.HubSession.Tab;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The hub's Group tab for a player in several groups. */
class HubGroupTabTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));

    private final MemoryGroupStore store = new MemoryGroupStore();
    private GroupService groups;
    private net.ofatech.helixcore.application.contract.ContractService contracts;
    private static final net.ofatech.helixcore.domain.model.contract.Contract.Offer PEACE =
            new net.ofatech.helixcore.domain.model.contract.Contract.Offer(
                    net.ofatech.helixcore.domain.model.contract.Contract.NON_AGGRESSION,
                    net.ofatech.helixcore.domain.model.contract.Contract.Side.PAYER,
                    List.of(),
                    "",
                    0,
                    7);
    private Tab tab;
    private String party;
    private String pack;

    @BeforeEach
    void start() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        groups = new GroupService(TestTables.fresh(), store, powers);
        groups.register(new Group.Type("pack", "Pack", 0, List.of("beta", "alpha"), true, true, 0));
        contracts = new net.ofatech.helixcore.application.contract.ContractService(
                TestTables.fresh(),
                new net.ofatech.helixcore.application.contract.MemoryContractStore(),
                groups,
                java.time.Clock.systemUTC(),
                (one, other) -> false);
        tab = HubTabs.group(
                groups,
                contracts,
                new net.ofatech.helixcore.application.contract.ContractWords(contracts, groups),
                null,
                new net.ofatech.helixcore.application.group.FactionCommands(
                        groups,
                        new net.ofatech.helixcore.application.group.DiplomacyCommands(
                                groups, p -> true, java.time.Clock.systemUTC()),
                        (p, text) -> text.fallbackText(),
                        java.time.Clock.systemUTC()),
                id -> id.equals(ANA.value()) ? "Ana" : "Bo");
        party = groups.create(ANA, "party", "Day Party").value().id();
        pack = groups.create(ANA, "pack", "Night Pack").value().id();
    }

    private Card card(PlayerId player, String title) {
        return tab.page(player).cards().stream()
                .filter(shown -> shown.title().equals(title))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no card " + title));
    }

    @Test
    void whatASecondPressConfirmsIsWhatLeavingAndCancellingWouldDoNow() {
        String cy = groups.create(CY, "pack", "Cy Pack").value().id();
        groups.load(CY);
        String offered = contracts.offer(CY, cy, party, PEACE).value().id();
        Card cancel = card(ANA, "Turn down the offer of Cy Pack");
        Card disband = card(ANA, "Disband Day Party");
        assertThat(disband.body()).contains("Cy Pack");

        contracts.sign(CY, cy, offered);
        contracts.sign(ANA, party, offered).value();
        assertThat(card(ANA, "Disband Day Party").stakes()).isNotEqualTo(disband.stakes());

        Card open = card(ANA, "Cancel the contract with Cy Pack");
        assertThat(open.stakes()).isNotEqualTo(cancel.stakes());
        contracts.cancel(CY, cy, offered).value();
        Card agreed = card(ANA, "Cancel the contract with Cy Pack");
        assertThat(agreed.stakes()).isNotEqualTo(open.stakes());
        assertThat(agreed.body()).contains("ends it now");
    }

    @Test
    void aWarThatStartedInBetweenIsShownBeforeLeavingIsConfirmed() {
        groups.load(BO);
        groups.load(CY);
        groups.register(new Group.Type(
                "clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, java.util.Map.of()));
        String mine = groups.create(ANA, "clan", "Ana Clan").value().id();
        groups.invite(ANA, mine, BO);
        groups.accept(BO, mine).value();
        Card leave = leaveCard(BO, mine);
        String cy = groups.create(CY, "clan", "Cy Clan").value().id();

        groups.war(CY, cy, mine).value();

        Card later = leaveCard(BO, mine);
        assertThat(later.stakes()).isNotEqualTo(leave.stakes());
        assertThat(later.body()).contains("war");
    }

    // The tab shows the selected group.
    private Card leaveCard(PlayerId player, String groupId) {
        groups.select(player, groupId);
        return card(player, "Leave Ana Clan");
    }

    @Test
    void aFactionIsJoinedFromTheTabOnTheSecondPress() {
        groups.load(BO);
        groups.register(new Group.Type(
                "clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, java.util.Map.of()));
        String mine = groups.create(ANA, "clan", "Ana Clan").value().id();
        String other = groups.create(BO, "clan", "Bo Clan").value().id();
        groups.factions().invite(BO, other, mine, "Pact").value();
        groups.select(ANA, mine);
        var session = new HubSession(ANA, List.of(tab));
        String join = card(ANA, "Offer: Pact").action();

        assertThat(tab.confirmed(ANA, join, "what was shown before"))
                .contains("Press Join again")
                .doesNotContain("command");
        session.act(join);
        assertThat(groups.factions().all()).isEmpty();
        session.act(join);
        assertThat(groups.factions().all()).hasSize(1);
    }

    private String press(PlayerId player, String title) {
        return tab.act(player, card(player, title).action());
    }

    private List<String> titles(PlayerId player) {
        return tab.page(player).cards().stream().map(Card::title).toList();
    }

    @Test
    void everyGroupHasACardAndTheMainOneIsMarked() {
        assertThat(card(ANA, "Day Party").note()).isEqualTo("Main group, selected");
        assertThat(card(ANA, "Day Party").button()).isEmpty();
        assertThat(card(ANA, "Night Pack").note()).isEmpty();
        assertThat(card(ANA, "Night Pack").button()).isEqualTo("Select");
    }

    @Test
    void aWarWithASideOfSeveralGroupsIsAnsweredFromTheTab() {
        groups.register(new Group.Type(
                "clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, java.util.Map.of()));
        PlayerId cy = PlayerId.of(new UUID(0, 3));
        List.of(ANA, BO, cy).forEach(groups::load);
        String ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        String bo = groups.create(BO, "clan", "Bo Clan").value().id();
        String other = groups.create(cy, "clan", "Cy Clan").value().id();
        groups.factions().invite(ANA, ana, bo, "Pact");
        groups.factions().accept(BO, bo, ana);
        assertThat(groups.war(cy, other, ana).isSuccess()).isTrue();

        assertThat(press(cy, "Pact")).contains("Pact");

        assertThat(groups.offers(ANA, ana)).hasSize(1);
        press(ANA, "Ana Clan");
        assertThat(press(ANA, "Peace offered by Cy Clan")).contains("Cy Clan");
        assertThat(groups.wars()).isEmpty();

        groups.offer(ANA, ana, other, net.ofatech.helixcore.domain.model.group.Relation.Kind.ALLY);
        press(cy, "Alliance offered by Pact");

        assertThat(groups.between(other, ana)).isPresent();
    }

    @Test
    void makeMainAcceptAndApproveWorkFromTheTab() {
        press(ANA, "Night Pack");
        assertThat(card(ANA, "Night Pack").button()).isEqualTo("Make main");
        assertThat(press(ANA, "Night Pack")).isEqualTo("Night Pack is your main group now.");
        assertThat(groups.of(ANA).orElseThrow().id()).isEqualTo(pack);

        groups.invite(ANA, party, BO);
        assertThat(press(BO, "Invitation to Day Party")).isEqualTo("You joined Day Party.");

        groups.open(ANA, pack, true);
        groups.request(BO, pack);
        press(ANA, "Refuse Bo");
        assertThat(titles(ANA)).doesNotContain("Approve Bo", "Refuse Bo");
        groups.request(BO, pack);
        press(ANA, "Approve Bo");
        assertThat(groups.all(BO)).hasSize(2);
    }

    @Test
    void theCardsBelowShowTheSelectedGroup() {
        assertThat(tab.page(ANA).title()).isEqualTo("Day Party");
        assertThat(titles(ANA)).contains("Disband Day Party");

        press(ANA, "Night Pack");

        assertThat(tab.page(ANA).title()).isEqualTo("Night Pack");
        assertThat(titles(ANA)).contains("Disband Night Pack").doesNotContain("Disband Day Party");
    }

    @Test
    void leavingActsOnTheSelectedGroupOnly() {
        groups.invite(ANA, party, BO);
        groups.accept(BO);
        groups.invite(ANA, pack, BO);
        groups.accept(BO);
        press(BO, "Night Pack");

        assertThat(press(BO, "Leave Night Pack")).isEqualTo("You left Night Pack.");

        assertThat(groups.all(BO)).extracting(Group::id).containsExactly(party);
    }

    @Test
    void aRefusedMainChangeSaysWhy() {
        groups.main(ANA, pack);
        press(ANA, "Day Party");

        assertThat(press(ANA, "Day Party")).isEqualTo("The main group can be changed once every 24 hours.");
    }

    @Test
    void aPlayerInNoGroupStillSeesTheirInvitations() {
        groups.invite(ANA, party, BO);

        assertThat(tab.page(BO).title()).isEqualTo("No group");
        assertThat(titles(BO)).containsExactly("Invitation to Day Party");
    }

    @Test
    void theTabSaysWhyThereIsNoMainGroup() {
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), true, true, 0, 1, true, Map.of()));
        String clan = groups.create(ANA, "clan", "Ana Clan").value().id();
        groups.invite(ANA, clan, BO);
        groups.accept(BO);
        String enemy = groups.create(CY, "clan", "Cy Clan").value().id();
        groups.war(CY, enemy, clan);
        String title = "You have no main group";
        assertThat(titles(BO)).doesNotContain(title);

        groups.leave(BO);
        assertThat(titles(BO)).as("in no group at all").containsExactly(title);
        assertThat(card(BO, title).body()).contains("Cy Clan against Ana Clan");

        groups.invite(ANA, party, BO);
        groups.accept(BO);
        assertThat(titles(BO)).startsWith(title, "Day Party");

        groups.endWarByAdmin(groups.wars().getFirst().id());
        assertThat(titles(BO)).doesNotContain(title);
    }

    /** Ana's and Cy's clans, both selected; Bo is a member of Ana's. */
    private String[] clans() {
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), true, true, 0, 1, true, Map.of()));
        String mine = groups.create(ANA, "clan", "Ana Clan").value().id();
        groups.invite(ANA, mine, BO);
        groups.accept(BO);
        groups.select(ANA, mine);
        return new String[] {mine, groups.create(CY, "clan", "Cy Clan").value().id()};
    }

    @Test
    void relationshipsShowWithTheirState() {
        String[] ids = clans();
        groups.rival(CY, ids[1], ids[0]);
        assertThat(card(ANA, "Cy Clan").note()).isEqualTo("Rival");
        assertThat(card(ANA, "Cy Clan").button()).as("Cy declared it").isEmpty();
        assertThat(card(CY, "Ana Clan").button()).isEqualTo("End");

        groups.war(CY, ids[1], ids[0]);
        assertThat(card(ANA, "Cy Clan").note()).isEqualTo("War in 24 h");
        assertThat(press(ANA, "Cy Clan")).isEqualTo("Offered peace to Cy Clan.");
        assertThat(press(CY, "Peace offered by Ana Clan")).isEqualTo("Ana Clan and you are at peace now.");
        assertThat(titles(ANA)).doesNotContain("Cy Clan");
    }

    @Test
    void onlyWhoMayManageThemGetsButtons() {
        String[] ids = clans();
        groups.offer(CY, ids[1], ids[0], Kind.PARTNER);
        assertThat(titles(BO)).doesNotContain("Partnership offered by Cy Clan");
        groups.offer(ANA, ids[0], ids[1], Kind.PARTNER);

        assertThat(card(BO, "Cy Clan").note()).isEqualTo("Partner");
        assertThat(card(BO, "Cy Clan").button()).isEmpty();
        assertThat(titles(BO)).doesNotContain("Show Cy Clan who is online");
        assertThat(card(ANA, "Cy Clan").button()).isEqualTo("End");
        assertThat(card(ANA, "Cy Clan").danger()).as("asks for a second press").isTrue();
        assertThat(card(ANA, "Cy Clan").body()).isEqualTo("Ending it stops everything you share with each other.");
        assertThat(press(ANA, "Cy Clan")).isEqualTo("Cy Clan and you are neutral now.");
    }

    @Test
    void anOfferIsAcceptedFromTheTab() {
        String[] ids = clans();
        groups.offer(CY, ids[1], ids[0], Kind.ALLY);

        assertThat(press(ANA, "Alliance offered by Cy Clan")).isEqualTo("Cy Clan and you are allies now.");

        assertThat(card(ANA, "Cy Clan").note()).isEqualTo("Ally");
        assertThat(card(ANA, "Cy Clan").body())
                .isEqualTo("Ending it takes away the protection allies give each other.");
        assertThat(titles(ANA)).doesNotContain("Alliance offered by Cy Clan");
    }

    @Test
    void partnersTickWhatTheyShare() {
        String[] ids = clans();
        groups.offer(CY, ids[1], ids[0], Kind.PARTNER);
        groups.offer(ANA, ids[0], ids[1], Kind.PARTNER);
        groups.load(ANA);
        assertThat(titles(CY)).doesNotContain("Online at your partners");

        assertThat(card(ANA, "Show Cy Clan who is online").button()).isEqualTo("Share");
        press(ANA, "Show Cy Clan who is online");
        assertThat(card(ANA, "Show Cy Clan who is online").button()).isEqualTo("Stop");
        press(ANA, "Share signals with Cy Clan");
        assertThat(card(ANA, "Share signals with Cy Clan").button()).isEqualTo("Stop");
        assertThat(card(ANA, "Show Cy Clan who is online").button())
                .as("ticking one keeps the other")
                .isEqualTo("Stop");
        press(CY, "Show Ana Clan who is online");

        assertThat(card(CY, "Online at your partners").body()).isEqualTo("Ana");
        press(ANA, "Show Cy Clan who is online");
        assertThat(titles(CY)).doesNotContain("Online at your partners");
    }

    @Test
    void theTabSaysFirstWhenNothingIsBeingSaved() {
        String warning = "Groups are not being saved";
        assertThat(titles(ANA)).doesNotContain(warning);

        store.kept = false;

        assertThat(titles(ANA)).startsWith(warning);
        assertThat(titles(BO)).as("also in no group").containsExactly(warning);
    }

    @Test
    void joiningAFactionTakesASecondPressAndSaysWhatEnds() {
        groups.register(new Group.Type(
                "clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, java.util.Map.of()));
        List.of(ANA, BO, CY).forEach(groups::load);
        String ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        String bo = groups.create(BO, "clan", "Bo Clan").value().id();
        String cy = groups.create(CY, "clan", "Cy Clan").value().id();
        groups.offer(BO, bo, cy, Kind.ALLY);
        groups.offer(CY, cy, bo, Kind.ALLY);
        groups.factions().invite(ANA, ana, bo, "Pact");
        groups.select(BO, bo);
        var session = new HubSession(BO, List.of(tab));
        Card offer = card(BO, "Offer: Pact");
        assertThat(offer.body()).contains("Founding Pact", "Bo Clan's alliance with Cy Clan");

        assertThat(session.act(offer.action()).notice()).contains("again");
        assertThat(groups.factions().all()).isEmpty();
        session.act(offer.action());

        assertThat(groups.factions().of(bo)).isPresent();
        Card faction = card(BO, "Faction: Pact");
        assertThat(faction.body()).contains("Ana Clan", "Bo Clan", "the faction ends");
        assertThat(faction.danger()).isTrue();
        press(BO, "Faction: Pact");
        assertThat(groups.factions().all()).isEmpty();
    }

    @Test
    void aSecretMembershipIsHiddenAtOnceAndShownOnlyOnASecondPress() {
        groups.register(new Group.Type(
                "coven", "Coven", 0, List.of("member", "elder"), false, true, 0, 3, true, java.util.Map.of(), true));
        List.of(ANA, BO).forEach(groups::load);
        String coven = groups.create(ANA, "coven", "Night Coven").value().id();
        groups.create(BO, "party", "Bo Party");
        groups.invite(ANA, coven, BO);
        groups.accept(BO, coven);

        assertThat(card(BO, "Membership of Night Coven").danger()).isFalse();
        press(BO, "Membership of Night Coven");

        Card hidden = card(BO, "Membership of Night Coven");
        assertThat(hidden.note()).isEqualTo("Secret member");
        assertThat(hidden.danger()).isTrue();
        groups.select(BO, coven);
        assertThat(card(BO, "Night Coven").button()).isEqualTo("Make main");
        assertThat(card(BO, "Night Coven").danger()).isTrue();
        assertThat(card(BO, "Night Coven").body()).contains("everybody will see");
        assertThat(titles(ANA)).doesNotContain("Membership of Night Coven");

        var session = new HubSession(BO, List.of(tab));
        String show = card(BO, "Membership of Night Coven").action();
        session.act(show);
        assertThat(card(BO, "Membership of Night Coven").note()).isEqualTo("Secret member");
        session.act(show);
        assertThat(groups.find(coven).orElseThrow().hidden()).isEmpty();
    }

    @Test
    void aRefusedButtonAnswersInThePlayersLanguage() {
        var marked = new net.ofatech.helixcore.application.group.FactionCommands(
                groups,
                new net.ofatech.helixcore.application.group.DiplomacyCommands(
                        groups, p -> true, java.time.Clock.systemUTC()),
                (p, words) -> "[" + words.key().orElse("") + "]",
                java.time.Clock.systemUTC());
        var contracts = new net.ofatech.helixcore.application.contract.ContractService(
                TestTables.fresh(),
                new net.ofatech.helixcore.application.contract.MemoryContractStore(),
                groups,
                java.time.Clock.systemUTC(),
                (one, other) -> false);
        var tab = HubTabs.group(
                groups,
                contracts,
                new net.ofatech.helixcore.application.contract.ContractWords(contracts, groups),
                null,
                marked,
                id -> "x");

        assertThat(tab.act(BO, "group-disband|" + party)).isEqualTo("[helixcore.refusal.group_not_owner]");
        assertThat(tab.act(BO, "relation-end|" + party + "|" + pack)).startsWith("[helixcore.refusal.");
    }

    private String[] factionPair() {
        groups.register(new Group.Type(
                "clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, java.util.Map.of()));
        List.of(ANA, BO, CY).forEach(groups::load);
        String[] ids = {
            groups.create(ANA, "clan", "Ana Clan").value().id(),
            groups.create(BO, "clan", "Bo Clan").value().id(),
            groups.create(CY, "clan", "Cy Clan").value().id()
        };
        groups.factions().invite(ANA, ids[0], ids[1], "Pact");
        groups.select(BO, ids[1]);
        return ids;
    }

    @Test
    void theHubAsksAgainWhenJoiningOrLeavingWouldDoSomethingElse() {
        String[] ids = factionPair();
        var session = new HubSession(BO, List.of(tab));
        String join = card(BO, "Offer: Pact").action();
        session.act(join);
        groups.offer(ANA, ids[0], ids[2], Kind.ALLY);
        groups.offer(CY, ids[2], ids[0], Kind.ALLY);

        assertThat(session.act(join).notice()).contains("again");
        assertThat(groups.factions().all()).isEmpty();
        session.act(join);
        assertThat(groups.factions().of(ids[1])).isPresent();

        String leave = card(BO, "Faction: Pact").action();
        session.act(leave);
        String pactId = groups.sideId(ids[0]);
        assertThat(pactId).isNotEqualTo(ids[0]);
        groups.offer(ANA, ids[0], ids[2], Kind.PARTNER);
        groups.offer(CY, ids[2], ids[0], Kind.PARTNER);
        assertThat(session.act(leave).notice()).contains("again");
        assertThat(groups.factions().all()).hasSize(1);
    }

    @Test
    void leavingAFactionDuringAWarIsRefusedAtTheFirstPress() {
        String[] ids = factionPair();
        groups.factions().accept(BO, ids[1], ids[0]);
        groups.war(ANA, ids[0], ids[2]).value();

        assertThat(card(BO, "Faction: Pact").danger()).isFalse();
    }

    @Test
    void anActionTheGroupTabDoesNotKnowDoesNothing() {
        assertThat(tab.act(BO, "group-nothing|" + party)).isEmpty();
        groups.invite(ANA, party, BO);
        groups.accept(BO, party);

        tab.act(BO, "group-nothing|" + party);

        assertThat(groups.find(party).orElseThrow().members()).contains(BO.value());
    }

    @Test
    void joiningAFactionDuringAWarIsRefusedAtTheFirstPress() {
        String[] ids = factionPair();
        groups.war(ANA, ids[0], ids[2]).value();

        assertThat(card(BO, "Offer: Pact").danger()).isFalse();
    }

    @Test
    void theHubDoesNotJoinAtOnceWhenAWarEndsAsTheButtonIsPressed() {
        String[] ids = factionPair();
        var session = new HubSession(BO, List.of(tab));
        store.heldWars.put(ids[1], java.util.Set.of("war"));
        Card offer = card(BO, "Offer: Pact");
        assertThat(offer.danger()).isFalse();
        // The war is over after the page was worked out for the press.
        store.afterHeldWars = () -> store.heldWars.clear();

        session.act(offer.action());

        assertThat(groups.factions().all()).isEmpty();
    }

    @Test
    void endingARelationshipThatChangedInBetweenAsksAgain() {
        groups.load(BO);
        groups.register(new Group.Type(
                "clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, java.util.Map.of()));
        String mine = groups.create(ANA, "clan", "Ana Clan").value().id();
        String other = groups.create(BO, "clan", "Bo Clan").value().id();
        groups.offer(ANA, mine, other, Kind.ALLY);
        groups.offer(BO, other, mine, Kind.ALLY);
        groups.select(ANA, mine);
        var session = new HubSession(ANA, List.of(tab));
        String end = card(ANA, "Bo Clan").action();
        session.act(end);
        groups.offer(ANA, mine, other, Kind.PARTNER);
        groups.offer(BO, other, mine, Kind.PARTNER);

        assertThat(session.act(end).notice()).contains("again");
        assertThat(groups.between(mine, other)).isPresent();
    }
}
