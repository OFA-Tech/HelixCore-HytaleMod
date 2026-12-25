package net.ofatech.helixcore.application.group;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.group.Relation;

/** Tells the members who are online what their groups became to others, and who joins which enemies they have. */
public final class RelationNews {

    /** Shows a player a short message. */
    @FunctionalInterface
    public interface Teller {
        void tell(PlayerId player, String title, String text);
    }

    private final GroupService groups;
    private final Teller teller;

    public RelationNews(GroupService groups, Teller teller) {
        this.groups = groups;
        this.teller = teller;
    }

    /** Tells the members of both sides who are online. */
    public void changed(Relation.Change change) {
        Relation relation = change.relation();
        Set<UUID> members = new HashSet<>();
        Stream.of(relation.first(), relation.second())
                .flatMap(side -> groups.groupsOf(side).stream())
                .forEach(group -> members.addAll(groups.onlineIn(group.id())));
        members.stream().map(PlayerId::of).forEach(member -> {
            String title = relation.kind() == Relation.Kind.WAR
                    ? Refusals.said(member, Text.key("helixcore.news.war", "War"))
                    : Refusals.said(member, Text.key("helixcore.news.groups", "Groups"));
            teller.tell(member, title, text(member, change.step(), relation));
        });
    }

    private String text(PlayerId reader, Relation.Step step, Relation relation) {
        List<String> names = Stream.of(relation.first(), relation.second())
                .map(side -> name(reader, side))
                .sorted()
                .toList();
        String both = Refusals.said(
                reader, Text.key("helixcore.command.both", "{a} and {b}").with("a", names.get(0), "b", names.get(1)));
        if (relation.kind() == Relation.Kind.WAR) {
            return switch (step) {
                case MADE ->
                    Refusals.said(
                                    reader,
                                    Text.key("helixcore.news.declared", "{name} declared war on {other}.")
                                            .with(
                                                    "name",
                                                    name(reader, relation.by()),
                                                    "other",
                                                    name(reader, relation.other(relation.by()))))
                            + " "
                            + starts(reader, relation);
                case FIGHTING ->
                    Refusals.said(
                            reader,
                            Text.key("helixcore.news.war_begun", "The war between {both} has begun.")
                                    .with("both", both));
                case ENDED ->
                    Refusals.said(
                            reader,
                            Text.key("helixcore.news.war_over", "The war between {both} is over.")
                                    .with("both", both));
            };
        }
        boolean ended = step == Relation.Step.ENDED;
        return switch (relation.kind()) {
            case PARTNER ->
                ended
                        ? Refusals.said(
                                reader,
                                Text.key("helixcore.news.not_partners", "{both} are no longer partners.")
                                        .with("both", both))
                        : Refusals.said(
                                reader,
                                Text.key("helixcore.command.partners_now", "{both} are partners now.")
                                        .with("both", both));
            case ALLY ->
                ended
                        ? Refusals.said(
                                reader,
                                Text.key("helixcore.command.no_longer_allies", "{both} are no longer allies.")
                                        .with("both", both))
                        : Refusals.said(
                                reader,
                                Text.key("helixcore.command.allies_now", "{both} are allies now.")
                                        .with("both", both));
            case RIVAL, WAR ->
                ended
                        ? Refusals.said(
                                reader,
                                Text.key("helixcore.news.not_rivals", "{both} are no longer rivals.")
                                        .with("both", both))
                        : Refusals.said(
                                reader,
                                Text.key("helixcore.news.rivals", "{both} are rivals now.")
                                        .with("both", both));
        };
    }

    private String starts(PlayerId reader, Relation war) {
        long hours = groups.hoursUntil(war.fightsFrom());
        String when = hours < 1
                ? Refusals.said(reader, Text.key("helixcore.diplomacy.at_once", "at once"))
                : hours == 1
                        ? Refusals.said(reader, Text.key("helixcore.diplomacy.in_hour", "in 1 hour"))
                        : Refusals.said(
                                reader,
                                Text.key("helixcore.diplomacy.in_hours", "in {number} hours")
                                        .with("number", hours));
        return Refusals.said(
                reader,
                Text.key("helixcore.news.starts", "The fighting starts {when}.").with("when", when));
    }

    private String name(PlayerId reader, String sideId) {
        String name = groups.sideName(sideId);
        return name.isEmpty()
                ? Refusals.said(reader, Text.key("helixcore.contract.gone_group", "a group that is no more"))
                : name;
    }

    public void joined(PlayerId player) {
        groups.of(player)
                .ifPresent(mine -> groups.relations(mine.id()).stream()
                        .filter(relation -> relation.kind() == Relation.Kind.WAR)
                        .forEach(war -> teller.tell(
                                player,
                                Refusals.said(player, Text.key("helixcore.news.war", "War")),
                                Refusals.said(
                                                player,
                                                Text.key("helixcore.news.at_war", "{name} is at war with {other}.")
                                                        .with(
                                                                "name",
                                                                mine.name(),
                                                                "other",
                                                                name(player, war.other(groups.sideId(mine.id())))))
                                        + (groups.hoursUntil(war.fightsFrom()) == 0
                                                ? ""
                                                : " " + starts(player, war)))));
    }
}
