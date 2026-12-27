package net.ofatech.helixcore.application.offer;

import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.PlayerArguments;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.offer.Offer;

/** What /hx-offer and /hx-offer-give answer. */
public final class OfferCommands {

    private final OfferService offers;
    private final Function<String, Optional<PlayerId>> online;

    public OfferCommands(OfferService offers, Function<String, Optional<PlayerId>> online) {
        this.offers = offers;
        this.online = online;
    }

    /** Both values empty lists the open offer. */
    public String run(PlayerId player, String pick, String refuse) {
        if (!refuse.isEmpty() && (!pick.isEmpty() || !refuse.equalsIgnoreCase("yes"))) {
            return say(player, Text.key("helixcore.offer.how_to_refuse", "To refuse, set only refuse to yes."));
        }
        Offer.State open = offers.current(player).orElse(null);
        if (open == null) {
            return say(player, Text.key("helixcore.offer.none", "No choice is open."));
        }
        if (!refuse.isEmpty()) {
            var refused = offers.refuse(player, open.number());
            return refused.isSuccess()
                    ? say(player, Text.key("helixcore.offer.refused", "You refused the choice."))
                    : Refusals.said(player, refused.error());
        }
        // No line: the mod or pack that made this offer is gone.
        Optional<String> line = offers.line(player);
        if (line.isEmpty()) {
            return say(
                    player,
                    Text.key(
                            "helixcore.offer.gone",
                            "This choice can no longer be made. To close it: Actions tab, Offer, Offer, refuse yes."));
        }
        if (pick.isEmpty()) {
            return line.get();
        }
        int index = pick.matches("\\d{1,3}") ? Integer.parseInt(pick) : 0;
        String name = offers.optionName(player, index).orElse("");
        var picked = offers.pick(player, open.number(), index);
        return picked.isSuccess()
                ? say(
                        player,
                        Text.key("helixcore.offer.chosen", "You chose {name}.").with("name", name))
                : Refusals.said(player, picked.error());
    }

    public String give(PlayerId admin, String who, String offerId) {
        PlayerId player = PlayerArguments.byNameOrId(who, online);
        if (player == null) {
            return say(
                    admin,
                    Text.key(
                                    "helixcore.command.nobody_online",
                                    "There is no player {name} online. For someone who is offline, give their player id.")
                            .with("name", who));
        }
        var given = offers.give(player, offerId);
        return given.isSuccess()
                ? say(
                        admin,
                        Text.key("helixcore.command.done_for", "Done: {name}.").with("name", who))
                : Refusals.said(admin, given.error());
    }

    private static String say(PlayerId player, Text text) {
        return Refusals.said(player, text);
    }
}
