package net.ofatech.helixcore.application.tribe;

import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.ports.Places;

/** The camp the player stands in, on the Home page. */
public final class CampHomeCard {

    private static final String ID = "helixcore:tribe-camp";

    private CampHomeCard() {}

    public static HomeCard of(CampCommands camps, Places places) {
        Function<PlayerId, Optional<CampCommands.Here>> here =
                player -> places.where(player).flatMap(spot -> camps.here(player, spot.world(), spot.x(), spot.z()));
        return HomeCard.of(ID, player -> card(here.apply(player).orElseGet(() -> camps.left(player))))
                .onlyFor(player -> here.apply(player).isPresent());
    }

    private static HubElement.Card card(CampCommands.Here here) {
        return HubElement.Card.of(ID, Text.of(here.title()), Text.of(here.body()));
    }
}
