package net.ofatech.helixcore.application.offer;

import java.util.List;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.offer.Offer;

/** The offers that ship with HelixCore. Nothing hands one out by itself. */
public final class OfferBuiltIns {

    private OfferBuiltIns() {}

    public static void register(OfferService offers, List<Ability> powers) {
        offers.register(
                "helixcore",
                Entries.BUILT_IN,
                new Offer(
                        "helixcore:random-power",
                        Text.key("helixcore.offer.random_power", "A random power"),
                        3,
                        0,
                        powers.stream()
                                .map(power -> new Offer.Option(power.id(), power.nameText(), power.id(), List.of()))
                                .toList()));
    }
}
