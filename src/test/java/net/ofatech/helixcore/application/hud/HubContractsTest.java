package net.ofatech.helixcore.application.hud;

import static net.ofatech.helixcore.application.contract.ContractWorld.ANA;
import static net.ofatech.helixcore.application.contract.ContractWorld.BO;
import static net.ofatech.helixcore.application.contract.ContractWorld.CY;
import static net.ofatech.helixcore.application.contract.ContractWorld.DEE;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.contract.ContractWorld;
import net.ofatech.helixcore.application.hud.HubSession.Card;
import net.ofatech.helixcore.application.hud.HubSession.Tab;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import org.junit.jupiter.api.Test;

/** The contracts in the hub's Group tab. */
class HubContractsTest {

    private static final String PEACE = "Non-aggression with ";

    private final ContractWorld world = new ContractWorld();
    private final Tab tab = HubTabs.group(
            world.groups,
            world.contracts,
            world.words,
            world.commands,
            new net.ofatech.helixcore.application.group.FactionCommands(
                    world.groups,
                    new net.ofatech.helixcore.application.group.DiplomacyCommands(
                            world.groups, p -> true, java.time.Clock.systemUTC()),
                    (p, text) -> text.fallbackText(),
                    java.time.Clock.systemUTC()),
            id -> "somebody");

    private List<String> titles(PlayerId player) {
        return tab.page(player).cards().stream().map(Card::title).toList();
    }

    private Card card(PlayerId player, String title) {
        return tab.page(player).cards().stream()
                .filter(shown -> shown.title().equals(title))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no card " + title + " in " + titles(player)));
    }

    private String press(PlayerId player, String title) {
        return tab.act(player, card(player, title).action());
    }

    @Test
    void anOfferIsSignedFromTheTabWithItsTermsInView() {
        world.peace("", "");
        Card offer = card(BO, PEACE + "Ana Clan");
        assertThat(offer.button()).isEqualTo("Sign");
        assertThat(offer.danger()).as("asks for a second press").isTrue();
        assertThat(offer.body()).contains("7 days", "join a group", "leaves their group");

        press(BO, PEACE + "Ana Clan");
        assertThat(card(BO, PEACE + "Ana Clan").button()).as("signed already").isEmpty();
        press(ANA, PEACE + "Bo Clan");
        assertThat(world.latest().state()).isEqualTo(State.SIGNED);
    }

    @Test
    void itemsComeBeforeTheSignature() {
        world.commands.delivery(ANA, BO, "Bo", "Iron:64", "Gold:10", "7", "", "");
        assertThat(card(BO, "Delivery with Ana Clan").button())
                .as("Ana has not paid")
                .isEmpty();
        assertThat(card(ANA, "Delivery with Bo Clan").button()).isEqualTo("Hand in");

        world.holds(ANA, "Gold", 10);
        press(ANA, "Delivery with Bo Clan");
        assertThat(card(ANA, "Delivery with Bo Clan").button()).isEqualTo("Sign");
        press(ANA, "Delivery with Bo Clan");
        press(BO, "Delivery with Ana Clan");

        assertThat(card(BO, "Delivery with Ana Clan").button()).isEqualTo("Hand in");
        assertThat(card(ANA, "Delivery with Bo Clan").button()).isEmpty();
    }

    @Test
    void onlyWhoMaySignGetsButtons() {
        world.peace("", "");
        assertThat(card(DEE, PEACE + "Bo Clan").button()).isEmpty();
        assertThat(titles(DEE)).doesNotContain("Take back the offer to Bo Clan");
        assertThat(card(ANA, "Take back the offer to Bo Clan").danger()).isTrue();
        assertThat(card(BO, "Turn down the offer of Ana Clan").danger()).isTrue();

        press(BO, "Turn down the offer of Ana Clan");
        assertThat(world.latest().state()).isEqualTo(State.CANCELLED);
        assertThat(card(ANA, PEACE + "Bo Clan").button()).isEmpty();
        assertThat(card(ANA, PEACE + "Bo Clan").note()).contains("turned it down");
    }

    @Test
    void bothHaveToCancel() {
        world.signedPeace();
        assertThat(card(ANA, "Cancel the contract with Bo Clan").danger()).isTrue();
        press(ANA, "Cancel the contract with Bo Clan");
        assertThat(titles(ANA)).doesNotContain("Cancel the contract with Bo Clan");
        assertThat(card(BO, PEACE + "Ana Clan").note()).contains("Ana Clan wants to cancel");
        press(BO, "Cancel the contract with Ana Clan");
        assertThat(world.latest().state()).isEqualTo(State.CANCELLED);
    }

    @Test
    void waitingItemsHaveACard() {
        world.peace("Gem:2", "");
        world.holds(ANA, "Gem", 2);
        press(ANA, PEACE + "Bo Clan");
        press(ANA, "Take back the offer to Bo Clan");
        assertThat(card(ANA, "Items to collect").corner()).isEqualTo("1");
        assertThat(titles(DEE)).doesNotContain("Items to collect");

        world.groups.disband(ANA, world.ana);
        world.contracts.tick();
        assertThat(tab.page(ANA).title()).isEqualTo("No group");
        press(ANA, "Items to collect");
        assertThat(titles(ANA)).doesNotContain("Items to collect");
    }

    @Test
    void theTargetOfHiredFightersSeesNothing() {
        world.commands.fighters(ANA, BO, "Bo", CY, "Cy", "2", "Gold:10", "7", "", "");
        assertThat(titles(BO)).contains("Hired fighters with Ana Clan");
        assertThat(titles(CY)).noneMatch(title -> title.contains("fighters"));
    }

    @Test
    void theTabSaysFirstWhenContractsAreNotSaved() {
        assertThat(titles(ANA)).doesNotContain("Contracts are not being saved");
        world.store.refuses = true;
        assertThat(titles(ANA)).startsWith("Contracts are not being saved");
    }
}
