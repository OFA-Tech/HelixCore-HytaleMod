package net.ofatech.helixcore.infrastructure.platforms.sciencecore;

import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.GroupsApi;
import net.ofatech.helixcore.api.NeedsApi;
import net.ofatech.helixcore.application.genetics.GeneChanges;
import net.ofatech.helixcore.application.genetics.GeneSickness;
import net.ofatech.helixcore.domain.model.need.Air;
import net.ofatech.helixcore.domain.model.need.Rating;
import net.ofatech.sciencecore.api.RadiationGuard;
import net.ofatech.sciencecore.api.RadiationNote;
import net.ofatech.sciencecore.api.RadiationRating;
import net.ofatech.sciencecore.api.ScienceCoreApi;
import net.ofatech.sciencecore.domain.event.RadiationCleared;
import net.ofatech.sciencecore.domain.event.RadiationTreated;
import net.ofatech.sciencecore.domain.model.radiation.Dose;
import net.ofatech.sciencecore.domain.model.radiation.Stage;
import net.ofatech.sciencecore.domain.science.Gas;

/** What HelixCore tells ScienceCore. The only class that names its types: touch it only from the link's start. */
public final class ScienceCoreLink {

    // The danger id races already use for radiation. It counts for every kind a race says nothing about.
    private static final String GENERAL = "multiversaltale:radiation";

    private static final String PLACES = "sciencecore:cosmic";

    private ScienceCoreLink() {}

    public static void start(
            LinkContext link, NeedsApi needs, GroupsApi groups, Consumer<Air> earth, GeneSickness genes) {
        start(link, needs, groups, ScienceCoreApi.get(), earth, genes);
    }

    static void start(
            LinkContext link,
            NeedsApi needs,
            GroupsApi groups,
            ScienceCoreApi science,
            Consumer<Air> earth,
            GeneSickness genes) {
        link.offer(RadiationRating.class, 0, (player, kind) -> factor(needs, PlayerId.of(player.value()), kind));
        link.offer(
                RadiationGuard.class,
                0,
                (victim, owner) -> owner.map(
                                from -> !groups.protectedFrom(PlayerId.of(from.value()), PlayerId.of(victim.value())))
                        .orElse(true));
        genes(link, science, genes);
        link.onStop(() -> earth.accept(Air.EARTH));
        earthAir(() -> Gas.EARTH_AIR, earth);
    }

    // Gas.EARTH_AIR is new in ScienceCore 0.3.1; an older one keeps the built-in shares, which are the same.
    static void earthAir(Supplier<Map<String, Double>> shares, Consumer<Air> earth) {
        try {
            Map<String, Double> air = shares.get();
            earth.accept(new Air(Map.of(
                    "nitrogen", air.get("N2"),
                    "oxygen", air.get("O2"),
                    "argon", air.get("Ar"),
                    "carbon-dioxide", air.get("CO2"))));
        } catch (LinkageError e) {
            // Nothing to tell anybody: the air does not change.
        }
    }

    private static void genes(LinkContext link, ScienceCoreApi science, GeneSickness genes) {
        genes.doses(player -> {
            var there = net.ofatech.sciencecore.domain.model.PlayerId.of(player.value());
            var dose = science.radiation().dose(there);
            var held = science.radiation().onHold(there);
            return dose.isFailure() || held.isFailure()
                    ? Optional.empty()
                    : Optional.of(sickness(dose.value(), held.value()));
        });
        link.onStop(genes::noDoses);
        link.onStop(science.events()
                .subscribe(
                        RadiationTreated.class,
                        event -> link.run(
                                () -> genes.treated(PlayerId.of(event.player().value()))))::close);
        link.onStop(science.events()
                .subscribe(
                        RadiationCleared.class,
                        event -> link.run(
                                () -> genes.cleared(PlayerId.of(event.player().value()))))::close);
        link.offer(
                RadiationNote.class,
                0,
                player -> genes.warned(PlayerId.of(player.value()))
                        ? Optional.of(net.ofatech.controlcore.domain.model.text.Text.key(
                                "helixcore.genes.may_change", "Your genes may change. Medicine prevents it."))
                        : Optional.empty());
    }

    private static GeneChanges.Sickness sickness(Dose dose, boolean onHold) {
        return new GeneChanges.Sickness(
                dose.quick(), dose.stage() != Stage.NONE, dose.stage() == Stage.ILLNESS, onHold, dose.treated());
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
