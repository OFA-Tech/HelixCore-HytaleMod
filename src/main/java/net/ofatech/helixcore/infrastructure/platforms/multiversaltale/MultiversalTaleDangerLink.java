package net.ofatech.helixcore.infrastructure.platforms.multiversaltale;

import java.util.Optional;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.NeedsApi;
import net.ofatech.multiversaltale.api.DangerRating;
import net.ofatech.multiversaltale.domain.model.danger.Rating;

/**
 * Tells MultiversalTale how players stand up to its dangers. A class of its own, since an older MultiversalTale has
 * no such interface and the rest of the link must still start there.
 */
final class MultiversalTaleDangerLink {

    private MultiversalTaleDangerLink() {}

    static void start(LinkContext link, NeedsApi needs) {
        link.offer(DangerRating.class, 0, new DangerRating() {
            @Override
            public Optional<Rating> rating(net.ofatech.multiversaltale.domain.model.PlayerId player, String danger) {
                return needs.rating(PlayerId.of(player.value()), danger).map(found -> Rating.valueOf(found.name()));
            }

            @Override
            public void exposed(
                    net.ofatech.multiversaltale.domain.model.PlayerId player, String danger, double strength) {
                needs.exposed(PlayerId.of(player.value()), danger, strength);
            }
        });
    }
}
