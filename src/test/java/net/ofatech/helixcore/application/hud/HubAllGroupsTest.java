package net.ofatech.helixcore.application.hud;

import static net.ofatech.helixcore.application.contract.ContractWorld.ANA;
import static net.ofatech.helixcore.application.contract.ContractWorld.BO;
import static net.ofatech.helixcore.application.contract.ContractWorld.CY;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.contract.ContractWorld;
import net.ofatech.helixcore.application.hud.HubSession.Card;
import net.ofatech.helixcore.application.hud.HubSession.Tab;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import org.junit.jupiter.api.Test;

/** The admins' tab "All groups". Cy is the admin. */
class HubAllGroupsTest {

    private final ContractWorld world = new ContractWorld();
    private boolean allowed = true;
    private final Tab tab = HubTabs.groupAdmin(
            world.groups,
            world.diplomacy,
            world.contracts,
            world.admin,
            creatures(),
            new net.ofatech.helixcore.application.group.FactionCommands(
                    world.groups,
                    new net.ofatech.helixcore.application.group.DiplomacyCommands(
                            world.groups, p -> true, java.time.Clock.systemUTC()),
                    (p, text) -> text.fallbackText(),
                    java.time.Clock.systemUTC()),
            id -> "player " + id.getLeastSignificantBits(),
            player -> allowed && player.equals(CY));

    private List<Card> cards(PlayerId player) {
        return tab.page(player).cards();
    }

    private Card card(String title) {
        return cards(CY).stream()
                .filter(shown -> shown.title().equals(title))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no card " + title + " in "
                        + cards(CY).stream().map(Card::title).toList()));
    }

    @Test
    void itListsGroupsWarsContractsAndMoves() {
        assertThat(card("Ana Clan").body()).contains("player 1", "2 members");
        world.signedPeace();
        world.groups.war(CY, world.cy, world.bo);
        assertThat(card("Non-aggression").body()).contains("Ana Clan", "Bo Clan");
        assertThat(card("Non-aggression").danger()).isTrue();
        assertThat(card("Cy Clan against Bo Clan").danger()).isTrue();

        tab.act(CY, card("Non-aggression").action());
        assertThat(world.latest().state()).isEqualTo(State.CANCELLED);
        tab.act(CY, card("Cy Clan against Bo Clan").action());
        assertThat(world.groups.wars()).isEmpty();
    }

    @Test
    void anUnknownMoveOffersBothAnswersWithTheWarningInView() {
        world.unknownPayment();
        assertThat(card("It moved: 10 Gold of player 1").danger()).isTrue();
        assertThat(card("It moved: 10 Gold of player 1").body()).contains("loses or doubles");
        assertThat(card("It did not move: 10 Gold of player 1").body()).contains("loses or doubles");

        tab.act(CY, card("It moved: 10 Gold of player 1").action());
        assertThat(world.contracts.unfinishedMoves()).isEmpty();
    }

    @Test
    void aMoveTheFileAnswersOffersOnlyThatAnswer() {
        world.unknownPayment();
        String wrong = card("It did not move: 10 Gold of player 1").action();
        world.joinsWithNumber(Long.MAX_VALUE);
        assertThat(cards(CY)).noneMatch(shown -> shown.title().startsWith("It did not move"));
        assertThat(card("It moved: 10 Gold of player 1").body()).doesNotContain("loses or doubles");

        assertThat(tab.act(CY, wrong)).contains("shows that the items left the bag");
        assertThat(world.contracts.unfinishedMoves()).hasSize(1);
    }

    @Test
    void whatTheAdminsSecondPressConfirmsIsWhatItWouldDoNow() {
        world.peace("", "");
        String offered = card("Non-aggression").stakes();
        world.contracts.sign(ANA, world.ana, world.latest().id()).value();
        assertThat(card("Non-aggression").stakes()).isNotEqualTo(offered);

        world.unknownPayment();
        String unknown = card("It moved: 10 Gold of player 1").stakes();
        world.joinsWithNumber(Long.MAX_VALUE);
        assertThat(card("It moved: 10 Gold of player 1").stakes()).isNotEqualTo(unknown);
    }

    @Test
    void theDamagedCardNamesTheCopiesOfFilesThatCouldNotBeRead() {
        world.groupStore.setAside = "groups.json is in groups.json.broken.";
        world.store.setAside = "contracts.json is in contracts.json.broken-2.";

        assertThat(card("Damaged entries").body()).contains("groups.json.broken", "contracts.json.broken-2");
    }

    @Test
    void damagedEntriesHaveACard() {
        assertThat(cards(CY)).noneMatch(shown -> shown.title().equals("Damaged entries"));
        world.store.damaged = 2;

        assertThat(card("Damaged entries").body()).contains("2", "contracts.json");
    }

    private net.ofatech.helixcore.api.IndividualsApi.Damaged lost =
            new net.ofatech.helixcore.api.IndividualsApi.Damaged(0, 0);

    // Only the count is asked of it here.
    private net.ofatech.helixcore.api.IndividualsApi creatures() {
        return (net.ofatech.helixcore.api.IndividualsApi) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.api.IndividualsApi.class},
                (proxy, method, args) -> lost);
    }

    @Test
    void whoIsNoAdminSeesNothingOfDamagedEntries() {
        world.store.damaged = 2;
        allowed = false;

        assertThat(cards(CY)).isEmpty();
    }

    @Test
    void damagedCreatureRecordsAreOnTheCard() {
        lost = new net.ofatech.helixcore.api.IndividualsApi.Damaged(3, 1);

        assertThat(card("Damaged entries").body())
                .contains("creature records that could not be read: 3", "without a readable owner: 1");
    }

    @Test
    void nobodyElseSeesOrDoesAnything() {
        world.signedPeace();
        String action = card("Non-aggression").action();
        assertThat(cards(ANA)).isEmpty();
        assertThat(tab.act(BO, action)).contains("may not");

        allowed = false;
        assertThat(cards(CY)).isEmpty();
        assertThat(tab.act(CY, action)).contains("may not");
        assertThat(world.latest().state()).isEqualTo(State.SIGNED);
    }

    @Test
    void onlyAdminsSeeAFactionAndTheyAreToldWhichWarsEndingItEnds() {
        world.groups
                .factions()
                .invite(ContractWorld.ANA, world.ana, world.bo, "Pact")
                .value();
        world.groups.factions().accept(ContractWorld.BO, world.bo, world.ana).value();
        world.groups.war(ContractWorld.ANA, world.ana, world.cy).value();
        allowed = true;

        Card faction = cards(CY).stream()
                .filter(card -> card.title().equals("Pact"))
                .findFirst()
                .orElseThrow();
        assertThat(faction.body()).contains("This ends its war with Cy Clan");
        assertThat(faction.danger()).isTrue();
        assertThat(cards(ContractWorld.ANA)).isEmpty();
        assertThat(tab.act(ContractWorld.ANA, faction.action())).isEqualTo("You may not do that.");

        assertThat(tab.act(CY, faction.action())).isEqualTo("Pact has ended.");
        assertThat(world.groups.wars()).isEmpty();
    }

    @Test
    void theAdminIsAskedAgainWhenEndingWouldDoSomethingElse() {
        world.groups
                .factions()
                .invite(ContractWorld.ANA, world.ana, world.bo, "Pact")
                .value();
        world.groups.factions().accept(ContractWorld.BO, world.bo, world.ana).value();
        allowed = true;
        var session = new HubSession(CY, List.of(tab));
        String end = card("Pact").action();
        session.act(end);
        world.groups.war(ContractWorld.ANA, world.ana, world.cy).value();

        assertThat(session.act(end).notice()).contains("again");
        assertThat(world.groups.factions().all()).hasSize(1);
        assertThat(session.act(end).notice()).isEqualTo("Pact has ended.");
    }

    @Test
    void aWarIsStillTheSameWarWhenItsClockHasMoved() {
        world.groups.war(CY, world.cy, world.bo);
        var session = new HubSession(CY, List.of(tab));
        String end = card("Cy Clan against Bo Clan").action();
        session.act(end);
        world.after(java.time.Duration.ofHours(2));

        session.act(end);

        assertThat(world.groups.wars()).isEmpty();
    }

    @Test
    void damagedGroupsAndHeldFactionsAreOnTheDamagedCard() {
        allowed = true;
        world.groupStore.damagedGroups = 2;
        world.groupStore.heldFactions = 1;

        assertThat(card("Damaged entries").body())
                .contains("groups that could not be read: 2", "factions that are held back: 1")
                .doesNotContain("ended groups");
        world.groupStore.nameless = true;
        assertThat(card("Damaged entries").body()).contains("Contracts of ended groups wait");
    }

    @Test
    void theAdminsSecondPressAsksAgainAfterTheDealWasSigned() {
        world.peace("", "");
        var session = new HubSession(CY, List.of(tab));
        String end = card("Non-aggression").action();
        session.act(end);
        world.contracts.sign(ANA, world.ana, world.latest().id()).value();

        assertThat(session.act(end).notice()).contains("again");
        assertThat(world.latest().state()).isNotEqualTo(State.CANCELLED);
    }
}
