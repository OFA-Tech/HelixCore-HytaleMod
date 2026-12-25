package net.ofatech.helixcore.application.group;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.FactionsApi;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.domain.model.group.Faction;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;

/**
 * What the faction commands and the hub do, for the group the player selected. Refusals are said in the player's
 * language; a command that ends something says what, and does it when used again. Only groups are ever named, never
 * their members, so nothing here shows who is secretly in a group.
 */
public final class FactionCommands {

    public static final long CONFIRM_SECONDS = 30;
    private static final String AGAIN = " Use the command again within " + CONFIRM_SECONDS + " seconds to do it.";

    private record Asked(String what, long until) {}

    private final GroupService groups;
    private final FactionsApi factions;
    private final DiplomacyCommands diplomacy;
    private final BiFunction<PlayerId, Text, String> words;
    private final Clock clock;
    private final Map<PlayerId, Asked> asked = new ConcurrentHashMap<>();

    /**
     * @param words says a text in a player's language
     */
    public FactionCommands(
            GroupService groups, DiplomacyCommands diplomacy, BiFunction<PlayerId, Text, String> words, Clock clock) {
        this.groups = groups;
        this.factions = groups.factions();
        this.diplomacy = diplomacy;
        this.words = words;
        this.clock = clock;
    }

    public String show(PlayerId player) {
        String mine = groups.selectedId(player);
        Optional<Faction> faction = factions.of(mine);
        if (faction.isPresent()) {
            return faction.get().name() + ", " + about(faction.get()) + ".";
        }
        String offered = factions.invites(player, mine).stream()
                .map(invite -> invite.name() + " from " + name(invite.from()))
                .collect(Collectors.joining(", "));
        return name(mine) + " is in no faction." + (offered.isEmpty() ? "" : " Offered to it: " + offered + ".");
    }

    /** Such as "led by Ana Clan: Ana Clan, Bo Clan". */
    public String about(Faction faction) {
        return "led by " + name(faction.lead()) + ": "
                + faction.joined().keySet().stream().map(this::name).sorted().collect(Collectors.joining(", "));
    }

    /**
     * @param named the name of the other player's group; blank for their main one
     * @param name the faction's name; not read when the selected group has a faction already
     */
    public String invite(PlayerId player, PlayerId other, String otherName, String named, String name) {
        return diplomacy.withTarget(player, other, otherName, named, theirs -> {
            String mine = groups.selectedId(player);
            Result<Faction.Invite> done = factions.invite(player, mine, theirs.id(), name);
            if (!done.isSuccess()) {
                return refused(player, done.error());
            }
            return theirs.name() + " is asked to "
                    + (done.value().factionId().isEmpty()
                            ? "found " + done.value().name() + " with " + name(mine) + "."
                            : "join " + done.value().name() + ".");
        });
    }

    /** Takes the offer a group of the other player made to the selected group; asks first. */
    public String accept(PlayerId player, PlayerId other, String otherName, String named) {
        String mine = groups.selectedId(player);
        Optional<Faction.Invite> open = factions.invites(player, mine).stream()
                .filter(invite -> groups.find(invite.from())
                        .filter(group -> group.ranks().containsKey(other.value())
                                && group.shows(other.value(), player.value())
                                && (named.isBlank() || group.isCalled(named)))
                        .isPresent())
                .findFirst();
        if (open.isEmpty()) {
            return refused(
                    player,
                    groups.may(player, mine, Group.Permission.RELATIONS)
                            ? Factions.noInvite()
                            : GroupService.noPermission());
        }
        String from = open.get().from();
        if (!mayJoin(mine, from)) {
            // Says why, and changes nothing.
            return join(player, mine, from, "");
        }
        String what = joining(player, mine, from);
        return confirmed(player, "join " + mine + " " + from + " " + what)
                ? join(player, mine, from, what)
                : what + AGAIN;
    }

    /** Whether no war stands in the way of taking that offer now. */
    public boolean mayJoin(String groupId, String fromGroupId) {
        return !groups.atWar(groupId) && !groups.atWar(fromGroupId);
    }

    /** What taking that offer does, for before it is taken. */
    public String joining(PlayerId player, String groupId, String fromGroupId) {
        boolean founding = factions.of(fromGroupId).isEmpty();
        String name = factions.of(fromGroupId)
                .map(Faction::name)
                .orElseGet(() -> factions.invites(player, groupId).stream()
                        .filter(invite -> invite.from().equals(fromGroupId))
                        .map(Faction.Invite::name)
                        .findFirst()
                        .orElse("a faction"));
        String ends = (founding ? Stream.of(groupId, fromGroupId) : Stream.of(groupId))
                .flatMap(id -> groups.relations(id).stream().map(relation -> ended(id, relation)))
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining(", "));
        String takes = founding ? "" : with(fromGroupId);
        return (founding ? "Founding " : "Joining ") + name + ": wars and relationships are the faction's from then on."
                + (ends.isEmpty() ? "" : " This ends " + ends + ".")
                + (takes.isEmpty() ? "" : " You take on its " + takes + ".");
    }

    private String ended(String groupId, Relation relation) {
        String other = groups.sideName(relation.other(groupId));
        return switch (relation.kind()) {
            case ALLY -> name(groupId) + "'s alliance with " + other;
            case PARTNER -> name(groupId) + "'s partnership with " + other;
            case RIVAL -> name(groupId) + "'s rivalry with " + other;
            case WAR -> null;
        };
    }

    /** Takes the offer if it still does what was shown; otherwise shows what it would do now. */
    public String join(PlayerId player, String groupId, String fromGroupId, String shown) {
        return join(player, groupId, fromGroupId, shown, AGAIN);
    }

    /** As the command does, saying in {@code again} how to confirm where there is no command. */
    public String join(PlayerId player, String groupId, String fromGroupId, String shown, String again) {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                String now = joining(player, groupId, fromGroupId);
                if (mayJoin(groupId, fromGroupId) && !now.equals(shown)) {
                    confirmed(player, "join " + groupId + " " + fromGroupId + " " + now);
                    return now + again;
                }
                return join(player, groupId, fromGroupId);
            }
        }
    }

    public String join(PlayerId player, String groupId, String fromGroupId) {
        boolean founding = factions.of(fromGroupId).isEmpty();
        Result<Faction> done = factions.accept(player, groupId, fromGroupId);
        if (!done.isSuccess()) {
            return refused(player, done.error());
        }
        return founding
                ? name(groupId) + " and " + name(fromGroupId) + " founded "
                        + done.value().name() + "."
                : name(groupId) + " joined " + done.value().name() + ".";
    }

    /** Takes the selected group out of its faction; asks first. */
    public String leave(PlayerId player) {
        String mine = groups.selectedId(player);
        if (!mayLeave(player, mine)) {
            // Says why, and changes nothing.
            return quit(player, mine);
        }
        String what = leaving(mine);
        return confirmed(player, "leave " + mine + " " + what) ? quit(player, mine) : what + AGAIN;
    }

    /** Whether the player could take this group out of its faction now. */
    public boolean mayLeave(PlayerId player, String groupId) {
        return factions.of(groupId).isPresent()
                && groups.may(player, groupId, Group.Permission.RELATIONS)
                && !groups.atWar(groupId);
    }

    /** What leaving would do, to be read before doing it. */
    public String leaving(String groupId) {
        String loses = with(groupId);
        return factions.of(groupId)
                .map(faction -> "Leaving " + faction.name() + ": " + name(groupId)
                        + " stands alone again, and the faction's wars and relationships stay behind."
                        + (loses.isEmpty() ? "" : " Those are its " + loses + ".")
                        + (faction.joined().size() > 2
                                ? ""
                                : " With one group left the faction ends, and that group takes them over."))
                .orElse("");
    }

    // The relationships of the group's side other than wars, such as "alliance with Cy Clan".
    private String with(String groupId) {
        String side = groups.sideId(groupId);
        return groups.relations(groupId).stream()
                .filter(relation -> relation.kind() != Relation.Kind.WAR)
                .map(relation -> kind(relation) + " with " + groups.sideName(relation.other(side)))
                .sorted()
                .collect(Collectors.joining(", "));
    }

    private static String kind(Relation relation) {
        return switch (relation.kind()) {
            case ALLY -> "alliance";
            case PARTNER -> "partnership";
            case RIVAL -> "rivalry";
            case WAR -> "war";
        };
    }

    public String quit(PlayerId player, String groupId) {
        Result<Faction> done = factions.leave(player, groupId);
        return done.isSuccess() ? name(groupId) + " left " + done.value().name() + "." : refused(player, done.error());
    }

    public String remove(PlayerId player, String groupName) {
        String other = member(player, groupName);
        Result<Faction> done = factions.remove(player, groups.selectedId(player), other);
        return done.isSuccess()
                ? name(other) + " is out of " + done.value().name() + "."
                : refused(player, done.error());
    }

    public String lead(PlayerId player, String groupName) {
        String other = member(player, groupName);
        Result<Faction> done = factions.lead(player, groups.selectedId(player), other);
        return done.isSuccess()
                ? name(other) + " leads " + done.value().name() + " now."
                : refused(player, done.error());
    }

    // The id of the group of that name in the selected group's faction; empty when it has none of that name.
    private String member(PlayerId player, String groupName) {
        return factions.of(groups.selectedId(player)).stream()
                .flatMap(faction -> faction.joined().keySet().stream())
                .filter(id -> groups.find(id)
                        .filter(group -> group.isCalled(groupName))
                        .isPresent())
                .findFirst()
                .orElse("");
    }

    /** Ends a faction by its name, for admins; says which wars end and asks first. */
    public String end(PlayerId admin, String name) {
        Optional<Faction> faction = factions.all().stream()
                .filter(one -> one.name().equalsIgnoreCase(name))
                .findFirst();
        if (faction.isEmpty()) {
            return refused(admin, Factions.noSuchFaction());
        }
        String what = ending(faction.get());
        return confirmed(admin, "end " + faction.get().id() + " " + what)
                ? end(admin, faction.get())
                : "Ending " + faction.get().name() + ": " + what + AGAIN;
    }

    /** What an admin ending it does, for before it is done. */
    public String ending(Faction faction) {
        String wars = groups.wars().stream()
                .filter(war -> war.has(faction.id()))
                .map(war -> "its war with " + groups.sideName(war.other(faction.id())))
                .collect(Collectors.joining(", "));
        String others = with(faction.lead());
        return (wars.isEmpty() ? "It has no wars. " : "This ends " + wars + ". ")
                + (others.isEmpty() ? "Its other relationships end too." : "Its " + others + " ends too.");
    }

    public String end(PlayerId admin, Faction faction) {
        Result<Faction> done = factions.end(faction.id());
        return done.isSuccess() ? faction.name() + " has ended." : refused(admin, done.error());
    }

    /** The player's groups of a secret kind that they could hide being in, or hide already. */
    public List<Group> hideable(PlayerId player) {
        return groups.all(player).stream()
                // Who is hidden can always show themselves, also when the type is no longer secret.
                .filter(group -> (groups.type(group).secret() || group.hidden().contains(player.value()))
                        && !group.owner().equals(player.value())
                        && !group.mains().containsKey(player.value()))
                .toList();
    }

    public String hide(PlayerId player, String groupName, boolean hidden) {
        return groups.named(player, groupName)
                .map(group -> hide(player, group, hidden))
                .orElseGet(() -> notIn(groupName));
    }

    public String hide(PlayerId player, Group group, boolean hidden) {
        Result<Group> done = groups.hide(player, group.id(), hidden);
        if (!done.isSuccess()) {
            return refused(player, done.error());
        }
        return hidden
                ? "Nobody outside " + group.name() + " can see that you are in it."
                : "Everybody can see that you are in " + group.name() + " now.";
    }

    /** Makes the group the player's main one; asks first when they hide being in it, as that shows it. */
    public String main(PlayerId player, String groupName) {
        Optional<Group> group = groups.named(player, groupName);
        if (group.isEmpty()) {
            return notIn(groupName);
        }
        if (group.get().hidden().contains(player.value())
                && !confirmed(player, "main " + group.get().id())) {
            return showing(group.get()) + AGAIN;
        }
        Result<Group> done = groups.main(player, group.get().id());
        return done.isSuccess() ? done.value().name() + " is your main group now." : refused(player, done.error());
    }

    /** The warning before a hidden group becomes the main one. */
    public static String showing(Group group) {
        return "A main group is never hidden: everybody will see that you are in " + group.name() + ".";
    }

    private static String notIn(String groupName) {
        return "You are in no group called " + groupName + ".";
    }

    /** Why the player was refused, in their language. */
    public String refused(PlayerId player, Error error) {
        return words.apply(player, error.message());
    }

    // Whether this was asked for a moment ago already; otherwise remembers that it was.
    private boolean confirmed(PlayerId player, String what) {
        long now = clock.instant().getEpochSecond();
        Asked before = asked.remove(player);
        if (before != null && before.what().equals(what) && now <= before.until()) {
            return true;
        }
        asked.put(player, new Asked(what, now + CONFIRM_SECONDS));
        return false;
    }

    private String name(String groupId) {
        return groups.find(groupId).map(Group::name).orElse("");
    }
}
