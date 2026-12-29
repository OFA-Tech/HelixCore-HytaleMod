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
import net.ofatech.helixcore.api.TribesApi;
import net.ofatech.helixcore.domain.model.group.Standing;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.ports.Places;

/** The camp the player stands in, or else the one their group befriended, on the Home page. */
public final class CampHomeCard {

    private static final String ID = "helixcore:tribe-camp";
    private static final String BEFRIEND = "befriend|";
    private static final String PART = "part|";
    private static final String TRADE = "helixcore:tribe-trade";
    private static final String BUY = "buy|";
    private static final String RAID = "helixcore:tribe-raid";
    private static final String TAKE = "raid|";

    private CampHomeCard() {}

    public static HomeCard of(CampCommands camps, CampTies ties, Places places) {
        Function<PlayerId, Optional<Camp>> shown = shown(camps, ties, places);
        return HomeCard.of(
                        ID,
                        player -> shown.apply(player)
                                .map(camp -> card(camps, ties, player, camp))
                                .orElseGet(() -> card(camps.left(player))))
                .onlyFor(player -> shown.apply(player).isPresent())
                .onClick(click -> pressed(ties, places, click));
    }

    /**
     * What the befriended camp sells, to those of the tied group who manage creatures. A card of its own, because a card
     * has one button.
     */
    public static HomeCard trade(CampCommands camps, CampTies ties, Places places) {
        Function<PlayerId, Optional<Camp>> shown = shown(camps, ties, places);
        Function<PlayerId, Optional<Camp>> sold =
                player -> shown.apply(player).filter(camp -> ties.mayPart(player, camp));
        Text title = Text.key("helixcore.tribe.card_trade", "Camp trade");
        Text body = Text.key("helixcore.tribe.card_trade_body", "The camp sells the wood it has above {count}.")
                .with("count", CampTies.KEPT);
        return HomeCard.of(TRADE, player -> {
                    HubElement.Card empty = HubElement.Card.of(TRADE, title, body);
                    return sold.apply(player)
                            .map(camp -> empty.withButton(HubButton.of(
                                    BUY + camp.id(),
                                    Text.key("helixcore.tribe.card_buy", "Buy {count} wood ({count} berries)")
                                            .with("count", CampTies.LOT))))
                            .orElse(empty);
                })
                .onlyFor(player -> sold.apply(player).isPresent())
                .onClick(click -> HubReply.of(ties.buy(click.player(), named(click), places.where(click.player()))));
    }

    /**
     * Taking wood from an enemy's camp. Only to a player who stands in it, so that it never tells where a camp is.
     */
    public static HomeCard raid(CampCommands camps, CampTies ties, Places places) {
        Function<PlayerId, Optional<Camp>> raided = player -> places.where(player)
                .flatMap(spot -> camps.at(spot.world(), spot.x(), spot.z()))
                .filter(camp -> ties.mayRaid(player, camp));
        Text title = Text.key("helixcore.tribe.card_raid", "Camp raid");
        Text body = Text.key(
                        "helixcore.tribe.card_raid_body",
                        "Take {count} wood while none of its warriors is near. Once a day for all raiders.")
                .with("count", CampTies.LOT);
        return HomeCard.of(RAID, player -> {
                    HubElement.Card empty = HubElement.Card.of(RAID, title, body);
                    return raided.apply(player)
                            .map(camp -> empty.withButton(HubButton.of(
                                            TAKE + camp.id(),
                                            Text.key("helixcore.tribe.card_take", "Raid ({count} wood)")
                                                    .with("count", CampTies.LOT))
                                    .dangerous()))
                            .orElse(empty);
                })
                .onlyFor(player -> raided.apply(player).isPresent())
                .onClick(click -> HubReply.of(ties.raid(click.player(), named(click))));
    }

    private static Function<PlayerId, Optional<Camp>> shown(CampCommands camps, CampTies ties, Places places) {
        return player -> places.where(player)
                .flatMap(spot -> camps.at(spot.world(), spot.x(), spot.z()))
                .or(() -> ties.mine(player));
    }

    private static UUID named(HubClick click) {
        String button = click.elementId();
        return UUID.fromString(button.substring(button.indexOf('|') + 1));
    }

    private static HubElement.Card card(CampCommands camps, CampTies ties, PlayerId player, Camp camp) {
        CampCommands.Here here = camps.here(player, camp);
        String body = here.body();
        if (camp.growth().town()) {
            body += " " + camps.say(player, Text.key("helixcore.tribe.card_town", "This camp is a town."));
        }
        for (Text line : ties.lines(player, camp)) {
            body += " " + camps.say(player, line);
        }
        for (TribesApi.Neighbour near : ties.neighbours(player, camp)) {
            body += " " + camps.say(player, neighbour(camps, player, camp, near));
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

    private static Text neighbour(CampCommands camps, PlayerId player, Camp from, TribesApi.Neighbour near) {
        return Text.key("helixcore.tribe.near", "Nearby: {kind} camp to the {direction}, {stance}.")
                .with(
                        "kind", camps.kindName(player, near.camp().kind()),
                        "direction", camps.say(player, direction(from, near.camp())),
                        "stance", camps.say(player, stance(near.standing())));
    }

    // North is towards negative z, as in the game.
    private static Text direction(Camp from, Camp to) {
        double angle = Math.atan2(
                to.centre().x() - from.centre().x(),
                from.centre().z() - to.centre().z());
        return switch ((int) Math.floorMod(Math.round(angle / (Math.PI / 4)), 8L)) {
            case 0 -> Text.key("helixcore.tribe.north", "north");
            case 1 -> Text.key("helixcore.tribe.north_east", "north-east");
            case 2 -> Text.key("helixcore.tribe.east", "east");
            case 3 -> Text.key("helixcore.tribe.south_east", "south-east");
            case 4 -> Text.key("helixcore.tribe.south", "south");
            case 5 -> Text.key("helixcore.tribe.south_west", "south-west");
            case 6 -> Text.key("helixcore.tribe.west", "west");
            default -> Text.key("helixcore.tribe.north_west", "north-west");
        };
    }

    private static Text stance(Standing.Kind kind) {
        return switch (kind) {
            case WAR -> Text.key("helixcore.tribe.near_war", "at war");
            case WAR_SOON -> Text.key("helixcore.tribe.near_war_soon", "war declared");
            case ALLY -> Text.key("helixcore.tribe.near_ally", "allied");
            case NEUTRAL -> Text.key("helixcore.tribe.near_neutral", "neutral");
        };
    }

    // The button names its camp, so a card left open never acts on another one.
    private static HubReply pressed(CampTies ties, Places places, HubClick click) {
        String button = click.elementId();
        UUID camp = named(click);
        return HubReply.of(
                button.startsWith(PART)
                        ? ties.partShown(click.player(), camp)
                        : ties.befriendShown(click.player(), camp, places.where(click.player())));
    }

    private static HubElement.Card card(CampCommands.Here here) {
        return HubElement.Card.of(ID, Text.of(here.title()), Text.of(here.body()));
    }
}
