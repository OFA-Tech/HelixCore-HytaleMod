package net.ofatech.helixcore.application.tribe;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.ports.Places;

/** The camp the player stands in, or else the one their group befriended, on the Home page. */
public final class CampHomeCard {

    private static final String ID = "helixcore:tribe-camp";
    private static final String BEFRIEND = "befriend|";
    private static final String PART = "part|";

    private CampHomeCard() {}

    public static HomeCard of(CampCommands camps, CampTies ties, Places places) {
        Function<PlayerId, Optional<Camp>> shown = player -> places.where(player)
                .flatMap(spot -> camps.at(spot.world(), spot.x(), spot.z()))
                .or(() -> ties.mine(player));
        return HomeCard.of(
                        ID,
                        player -> shown.apply(player)
                                .map(camp -> card(camps, ties, player, camp))
                                .orElseGet(() -> card(camps.left(player))))
                .onlyFor(player -> shown.apply(player).isPresent())
                .onClick(click -> pressed(ties, places, click));
    }

    private static HubElement.Card card(CampCommands camps, CampTies ties, PlayerId player, Camp camp) {
        CampCommands.Here here = camps.here(player, camp);
        String body = here.body();
        for (Text line : ties.lines(player, camp)) {
            body += " " + camps.say(player, line);
        }
        HubElement.Card card = card(new CampCommands.Here(here.title(), body));
        if (ties.mayPart(player, camp)) {
            return card.withButton(HubButton.of(PART + camp.id(), Text.key("helixcore.tribe.card_part", "Part"))
                    .dangerous());
        }
        return ties.mayBefriend(player, camp)
                ? card.withButton(HubButton.of(
                        BEFRIEND + camp.id(),
                        Text.key("helixcore.tribe.card_befriend", "Befriend ({count} berries)")
                                .with("count", CampTies.PRICE)))
                : card;
    }

    // The button names its camp, so a card left open never acts on another one.
    private static HubReply pressed(CampTies ties, Places places, HubClick click) {
        String button = click.elementId();
        UUID camp = UUID.fromString(button.substring(button.indexOf('|') + 1));
        return HubReply.of(
                button.startsWith(PART)
                        ? ties.partShown(click.player(), camp)
                        : ties.befriendShown(click.player(), camp, places.where(click.player())));
    }

    private static HubElement.Card card(CampCommands.Here here) {
        return HubElement.Card.of(ID, Text.of(here.title()), Text.of(here.body()));
    }
}
