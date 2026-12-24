package net.ofatech.helixcore.application.group;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;

/**
 * What {@code /hx-group-ally} and {@code /hx-group-unally} do: from the group the player selected to the main group
 * of the other player, unless another of theirs is named or one of theirs offered an alliance. The answers name both
 * groups.
 */
public final class AllianceCommands {

    private final GroupService groups;

    public AllianceCommands(GroupService groups) {
        this.groups = groups;
    }

    /**
     * Accepts the offer the selected group has from a group of the other player; without one, makes an offer.
     *
     * @param otherName the other player's name, for the answer
     * @param named the name of the other player's group; blank for their main one
     * @return what to tell the player
     */
    public String ally(PlayerId player, PlayerId other, String otherName, String named) {
        return offer(player, other, otherName, named, Relation.Kind.ALLY, "an alliance", "allies");
    }

    /** {@link #ally} for a partnership. */
    public String partner(PlayerId player, PlayerId other, String otherName, String named) {
        return offer(player, other, otherName, named, Relation.Kind.PARTNER, "a partnership", "partners");
    }

    /** {@link #ally} for peace. */
    public String peace(PlayerId player, PlayerId other, String otherName, String named) {
        return offer(player, other, otherName, named, Relation.Kind.WAR, "peace", "at peace");
    }

    private String offer(
            PlayerId player,
            PlayerId other,
            String otherName,
            String named,
            Relation.Kind kind,
            String what,
            String theyAre) {
        String mine = groups.selectedId(player);
        List<Group> offered = groups.offers(player, mine).stream()
                .filter(offer -> offer.kind() == kind)
                .flatMap(offer -> groups.find(offer.from()).stream())
                .filter(group -> group.ranks().containsKey(other.value()))
                .filter(group -> named.isBlank() || group.isCalled(named))
                .toList();
        if (offered.size() > 1 && named.isBlank()) {
            return otherName + " offers " + name(mine) + " " + what + " from several groups: "
                    + offered.stream().map(Group::name).collect(Collectors.joining(", "))
                    + ". Add --group=<name> to choose one.";
        }
        Optional<Group> theirs = offered.isEmpty() ? target(other, named) : Optional.of(offered.getFirst());
        if (theirs.isEmpty()) {
            return noTarget(other, otherName, named);
        }
        Result<Relation.Offer> done = kind == Relation.Kind.WAR
                ? groups.peace(player, mine, theirs.get().id())
                : groups.offer(player, mine, theirs.get().id(), kind);
        if (!done.isSuccess()) {
            return done.error().description();
        }
        String theirName = theirs.get().name();
        return done.value().accepted()
                ? name(mine) + " and " + theirName + " are " + theyAre + " now."
                : "Offered " + what + " from " + name(mine) + " to " + theirName + ". Its owner has to accept.";
    }

    /** Ends an alliance or takes an offer back; the parameters are those of {@link #ally}. */
    public String unally(PlayerId player, PlayerId other, String otherName, String named) {
        Optional<Group> theirs = target(other, named);
        if (theirs.isEmpty()) {
            return noTarget(other, otherName, named);
        }
        String mine = groups.selectedId(player);
        boolean allied = allied(mine, theirs.get().id());
        Result<Group> done = groups.unally(player, mine, theirs.get().id());
        if (!done.isSuccess()) {
            return done.error().description();
        }
        String both = name(mine) + " and " + done.value().name();
        return allied
                ? both + " are no longer allies."
                : both + " were not allies. An offer from " + name(mine) + " is taken back.";
    }

    private boolean allied(String groupId, String other) {
        return groups.relations(groupId).stream()
                .anyMatch(relation -> relation.has(other) && relation.kind() == Relation.Kind.ALLY);
    }

    private Optional<Group> target(PlayerId other, String named) {
        return named.isBlank() ? groups.of(other) : groups.named(other, named);
    }

    private String noTarget(PlayerId other, String otherName, String named) {
        if (named.isBlank() && !groups.all(other).isEmpty()) {
            return otherName + " has no main group now. Add --group=<name> to name one of their groups.";
        }
        return named.isBlank() ? otherName + " is in no group." : otherName + " is in no group called " + named + ".";
    }

    private String name(String groupId) {
        return groups.find(groupId).map(Group::name).orElse("");
    }
}
