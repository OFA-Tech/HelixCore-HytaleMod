package net.ofatech.helixcore.application.group;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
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
        String title = relation.kind() == Relation.Kind.WAR ? "War" : "Groups";
        String text = text(change.step(), relation);
        members.forEach(member -> teller.tell(PlayerId.of(member), title, text));
    }

    private String text(Relation.Step step, Relation relation) {
        String both = Stream.of(relation.first(), relation.second())
                .map(this::name)
                .sorted()
                .collect(Collectors.joining(" and "));
        if (relation.kind() == Relation.Kind.WAR) {
            return switch (step) {
                case MADE ->
                    name(relation.by()) + " declared war on " + name(relation.other(relation.by())) + "."
                            + starts(relation);
                case FIGHTING -> "The war between " + both + " has begun.";
                case ENDED -> "The war between " + both + " is over.";
            };
        }
        String are = switch (relation.kind()) {
            case PARTNER -> "partners";
            case ALLY -> "allies";
            case RIVAL, WAR -> "rivals";
        };
        return both + (step == Relation.Step.ENDED ? " are no longer " + are + "." : " are " + are + " now.");
    }

    private String starts(Relation war) {
        return " The fighting starts " + DiplomacyCommands.starting(groups.hoursUntil(war.fightsFrom())) + ".";
    }

    private String name(String sideId) {
        String name = groups.sideName(sideId);
        return name.isEmpty() ? "a group that is no more" : name;
    }

    /** Tells a player who joined the server which groups their main group is at war with. */
    public void joined(PlayerId player) {
        groups.of(player)
                .ifPresent(mine -> groups.relations(mine.id()).stream()
                        .filter(relation -> relation.kind() == Relation.Kind.WAR)
                        .forEach(war -> teller.tell(
                                player,
                                "War",
                                mine.name() + " is at war with " + name(war.other(groups.sideId(mine.id()))) + "."
                                        + (groups.hoursUntil(war.fightsFrom()) == 0 ? "" : starts(war)))));
    }
}
