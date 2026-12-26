package net.ofatech.helixcore.application.hud;

import java.util.Collection;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.api.GroupsApi;
import net.ofatech.helixcore.api.LevelsApi;
import net.ofatech.helixcore.api.StandingsApi;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.progress.Standing;

/** What a player online is, in a line: race, level, group and standings. */
public final class InfoCard {

    private InfoCard() {}

    /**
     * @param byName who is online under a name
     * @return the card for the one asking and the name asked about
     */
    public static BiFunction<PlayerId, String, String> of(
            Function<String, Optional<PlayerId>> byName,
            GeneticsApi genetics,
            LevelsApi levels,
            GroupsApi groups,
            StandingsApi standings,
            Supplier<Collection<Standing>> registered) {
        return (player, name) -> byName.apply(name)
                .map(other -> {
                    StringBuilder card = new StringBuilder(name);
                    card.append(": ")
                            .append(genetics.species(other)
                                    .map(Species::name)
                                    .orElseGet(() -> Refusals.said(
                                            player, Text.key("helixcore.command.of_no_species", "of no species"))));
                    card.append(", ")
                            .append(Refusals.said(
                                    player,
                                    Text.key("helixcore.command.card_level", "level {level}")
                                            .with("level", levels.of(other).level())));
                    groups.of(other)
                            .ifPresent(group -> card.append(", ")
                                    .append(Refusals.said(
                                            player,
                                            Text.key("helixcore.command.card_group", "of {group}")
                                                    .with("group", group.name()))));
                    for (var standing : registered.get()) {
                        standings
                                .rank(other, standing.id())
                                .ifPresent(rank -> card.append(", ")
                                        .append(standing.name())
                                        .append(": ")
                                        .append(rank.name()));
                    }
                    return card.append(".").toString();
                })
                .orElseGet(() -> Refusals.said(
                        player,
                        Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                .with("name", name)));
    }
}
