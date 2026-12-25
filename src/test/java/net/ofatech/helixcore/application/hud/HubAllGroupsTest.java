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
    void damagedEntriesHaveACard() {
        assertThat(cards(CY)).noneMatch(shown -> shown.title().equals("Damaged entries"));
        world.store.damaged = 2;

        assertThat(card("Damaged entries").body()).contains("2", "contracts.json");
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
}
