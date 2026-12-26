package net.ofatech.helixcore.infrastructure.platforms.sciencecore;

import java.util.Optional;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.GroupsApi;
import net.ofatech.helixcore.api.NeedsApi;
import net.ofatech.helixcore.domain.model.need.Rating;
import net.ofatech.sciencecore.api.RadiationGuard;
import net.ofatech.sciencecore.api.RadiationRating;

/** What HelixCore tells ScienceCore. The only class that names its types: touch it only from the link's start. */
public final class ScienceCoreLink {

    // The danger id races already use for radiation. It counts for every kind a race says nothing about.
    private static final String GENERAL = "multiversaltale:radiation";

    private static final String PLACES = "sciencecore:cosmic";

    private ScienceCoreLink() {}

    public static void start(LinkContext link, NeedsApi needs, GroupsApi groups) {
        link.offer(RadiationRating.class, 0, (player, kind) -> factor(needs, PlayerId.of(player.value()), kind));
        link.offer(
                RadiationGuard.class,
                0,
                (victim, owner) -> owner.map(
                                from -> !groups.protectedFrom(PlayerId.of(from.value()), PlayerId.of(victim.value())))
                        .orElse(true));
    }

    private static Optional<Double> factor(NeedsApi needs, PlayerId player, String kind) {
        String danger = kind;
        Optional<Rating> rating = needs.rating(player, danger);
        if (rating.isEmpty()) {
            danger = GENERAL;
            rating = needs.rating(player, danger);
        }
        // ScienceCore tells nobody who stands by a source; this question, asked while one reaches, is the only sign,
        // and carries no strength. Places are asked as cosmic, and the
        // mod that owns them feeds the general danger itself, but knows nothing of an entry for cosmic.
        if (rating.equals(Optional.of(Rating.STRONGER)) && !(PLACES.equals(kind) && GENERAL.equals(danger))) {
            needs.exposed(player, danger, 1);
        }
        return rating.map(found -> switch (found) {
            case IMMUNE, STRONGER -> 0.0;
            case RESISTANT -> 0.5;
            case NORMAL -> 1.0;
            case WEAK -> 2.0;
        });
    }
}
