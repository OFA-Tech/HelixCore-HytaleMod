package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.ofatech.controlcore.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

/** The info card: the player you look at first, or one picked from those online. */
class InfoTabTest {

    private final PlayerId player = PlayerId.of(UUID.randomUUID());
    private final AtomicReference<String> looked = new AtomicReference<>("Ann");

    private HubSession.Tab tab() {
        return HubTabs.info(
                () -> List.of("Ann", "Bob"),
                who -> Optional.ofNullable(looked.get()),
                (who, name) -> name + ": level 3.");
    }

    private static List<String> bodies(HubSession.Page page) {
        return page.cards().stream().map(HubSession.Card::body).toList();
    }

    @Test
    void thePlayerLookedAtIsShownFirstAndTheOthersCanBePicked() {
        HubSession.Page page = tab().page(player);

        assertThat(bodies(page).get(0)).isEqualTo("Ann: level 3.");
        assertThat(page.cards())
                .extracting(HubSession.Card::action)
                .filteredOn(action -> !action.isEmpty())
                .containsExactly("look|Ann", "look|Bob");
    }

    @Test
    void aPickedPlayerReplacesTheOneLookedAt() {
        HubSession.Tab tab = tab();
        tab.act(player, "look|Bob");

        assertThat(bodies(tab.page(player)).get(0)).isEqualTo("Bob: level 3.");
    }

    @Test
    void lookingAtNobodyShowsOnlyThePicks() {
        looked.set(null);

        assertThat(tab().page(player).cards()).hasSize(2);
    }
}
