package net.ofatech.helixcore.application.group;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.FactionsApi;
import net.ofatech.helixcore.application.Confirmations;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Refusals;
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

    private final GroupService groups;
    private final FactionsApi factions;
    private final DiplomacyCommands diplomacy;
    private final BiFunction<PlayerId, Text, String> words;
    private final Confirmations confirmations;

    /**
     * @param words says a text in a player's language
     */
    public FactionCommands(
            GroupService groups, DiplomacyCommands diplomacy, BiFunction<PlayerId, Text, String> words, Clock clock) {
        this.groups = groups;
        this.factions = groups.factions();
        this.diplomacy = diplomacy;
        this.words = words;
        this.confirmations = new Confirmations(clock);
    }

    public String show(PlayerId player) {
        String mine = groups.selectedId(player);
        Optional<Faction> faction = factions.of(mine);
        if (faction.isPresent()) {
            return faction.get().name() + ", " + about(player, faction.get()) + ".";
        }
        String offered = factions.invites(player, mine).stream()
                .map(invite -> say(
                        player,
                        Text.key("helixcore.command.faction_from", "{name} from {group}")
                                .with("name", invite.name(), "group", name(invite.from()))))
                .collect(Collectors.joining(", "));
        return say(
                        player,
                        Text.key("helixcore.command.no_faction", "{name} is in no faction.")
                                .with("name", name(mine)))
                + (offered.isEmpty()
                        ? ""
                        : " "
                                + say(
                                        player,
                                        Text.key("helixcore.command.faction_offered", "Offered to it: {list}.")
                                                .with("list", offered)));
    }

    /** Such as "led by Ana Clan: Ana Clan, Bo Clan". */
    public String about(PlayerId reader, Faction faction) {
        return Refusals.said(
                reader,
                Text.key("helixcore.diplomacy.about", "led by {name}: {list}")
                        .with(
                                "name",
                                name(faction.lead()),
                                "list",
                                faction.joined().keySet().stream()
                                        .map(this::name)
                                        .sorted()
                                        .collect(Collectors.joining(", "))));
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
            return done.value().factionId().isEmpty()
                    ? say(
                            player,
                            Text.key("helixcore.command.asked_found", "{name} is asked to found {faction} with {mine}.")
                                    .with(
                                            "name",
                                            theirs.name(),
                                            "faction",
                                            done.value().name(),
                                            "mine",
                                            name(mine)))
                    : say(
                            player,
                            Text.key("helixcore.command.asked_join", "{name} is asked to join {faction}.")
                                    .with(
                                            "name",
                                            theirs.name(),
                                            "faction",
                                            done.value().name()));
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
        return confirmations.confirmed(player, "join " + mine + " " + from + " " + what)
                ? join(player, mine, from, what)
                : what + " " + again(player);
    }

    /** Whether no war stands in the way of taking that offer now. */
    public boolean mayJoin(String groupId, String fromGroupId) {
        return !groups.atWar(groupId) && !groups.atWar(fromGroupId);
    }

    /** What taking that offer does, for before it is taken. */
    public String joining(PlayerId reader, String groupId, String fromGroupId) {
        boolean founding = factions.of(fromGroupId).isEmpty();
        String name = factions.of(fromGroupId)
                .map(Faction::name)
                .orElseGet(() -> factions.invites(reader, groupId).stream()
                        .filter(invite -> invite.from().equals(fromGroupId))
                        .map(Faction.Invite::name)
                        .findFirst()
                        .orElseGet(
                                () -> Refusals.said(reader, Text.key("helixcore.diplomacy.a_faction", "a faction"))));
        String ends = (founding ? Stream.of(groupId, fromGroupId) : Stream.of(groupId))
                .flatMap(id -> groups.relations(id).stream().map(relation -> ended(reader, id, relation)))
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining(", "));
        String takes = founding ? "" : with(reader, fromGroupId);
        String what = founding
                ? Refusals.said(
                        reader,
                        Text.key(
                                        "helixcore.diplomacy.founding",
                                        "Founding {name}: wars and relationships are the faction's from then on.")
                                .with("name", name))
                : Refusals.said(
                        reader,
                        Text.key(
                                        "helixcore.diplomacy.joining",
                                        "Joining {name}: wars and relationships are the faction's from then on.")
                                .with("name", name));
        return what
                + (ends.isEmpty()
                        ? ""
                        : " "
                                + Refusals.said(
                                        reader,
                                        Text.key("helixcore.diplomacy.this_ends", "This ends {list}.")
                                                .with("list", ends)))
                + (takes.isEmpty()
                        ? ""
                        : " "
                                + Refusals.said(
                                        reader,
                                        Text.key("helixcore.diplomacy.takes_on", "You take on its {list}.")
                                                .with("list", takes)));
    }

    private String ended(PlayerId reader, String groupId, Relation relation) {
        String mine = name(groupId);
        String other = groups.sideName(relation.other(groupId));
        return switch (relation.kind()) {
            case ALLY ->
                Refusals.said(
                        reader,
                        Text.key("helixcore.diplomacy.ends_alliance", "{name}'s alliance with {other}")
                                .with("name", mine, "other", other));
            case PARTNER ->
                Refusals.said(
                        reader,
                        Text.key("helixcore.diplomacy.ends_partnership", "{name}'s partnership with {other}")
                                .with("name", mine, "other", other));
            case RIVAL ->
                Refusals.said(
                        reader,
                        Text.key("helixcore.diplomacy.ends_rivalry", "{name}'s rivalry with {other}")
                                .with("name", mine, "other", other));
            case WAR -> null;
        };
    }

    /** Takes the offer if it still does what was shown; otherwise shows what it would do now. */
    public String join(PlayerId player, String groupId, String fromGroupId, String shown) {
        return join(player, groupId, fromGroupId, shown, " " + again(player));
    }

    /** As the command does, saying in {@code again} how to confirm where there is no command. */
    public String join(PlayerId player, String groupId, String fromGroupId, String shown, String again) {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                String now = joining(player, groupId, fromGroupId);
                if (mayJoin(groupId, fromGroupId) && !now.equals(shown)) {
                    confirmations.confirmed(player, "join " + groupId + " " + fromGroupId + " " + now);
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
                ? say(
                        player,
                        Text.key("helixcore.command.founded", "{name} and {other} founded {faction}.")
                                .with(
                                        "name",
                                        name(groupId),
                                        "other",
                                        name(fromGroupId),
                                        "faction",
                                        done.value().name()))
                : say(
                        player,
                        Text.key("helixcore.command.joined", "{name} joined {faction}.")
                                .with(
                                        "name",
                                        name(groupId),
                                        "faction",
                                        done.value().name()));
    }

    /** Takes the selected group out of its faction; asks first. */
    public String leave(PlayerId player) {
        String mine = groups.selectedId(player);
        if (!mayLeave(player, mine)) {
            // Says why, and changes nothing.
            return quit(player, mine);
        }
        String what = leaving(player, mine);
        return confirmations.confirmed(player, "leave " + mine + " " + what)
                ? quit(player, mine)
                : what + " " + again(player);
    }

    /** Whether the player could take this group out of its faction now. */
    public boolean mayLeave(PlayerId player, String groupId) {
        return factions.of(groupId).isPresent()
                && groups.may(player, groupId, Group.Permission.RELATIONS)
                && !groups.atWar(groupId);
    }

    /** What leaving would do, to be read before doing it. */
    public String leaving(PlayerId reader, String groupId) {
        String loses = with(reader, groupId);
        return factions.of(groupId)
                .map(
                        faction -> Refusals.said(
                                        reader,
                                        Text.key(
                                                        "helixcore.diplomacy.leaving",
                                                        "Leaving {faction}: {name} stands alone again, and the faction's wars and relationships stay behind.")
                                                .with("faction", faction.name(), "name", name(groupId)))
                                + (loses.isEmpty()
                                        ? ""
                                        : " "
                                                + Refusals.said(
                                                        reader,
                                                        Text.key(
                                                                        "helixcore.diplomacy.those_are",
                                                                        "Those are its {list}.")
                                                                .with("list", loses)))
                                + (faction.joined().size() > 2
                                        ? ""
                                        : " "
                                                + Refusals.said(
                                                        reader,
                                                        Text.key(
                                                                "helixcore.diplomacy.one_left",
                                                                "With one group left the faction ends, and that group takes them over."))))
                .orElse("");
    }

    // The relationships of the group's side other than wars, such as "alliance with Cy Clan".
    private String with(PlayerId reader, String groupId) {
        String side = groups.sideId(groupId);
        return groups.relations(groupId).stream()
                .filter(relation -> relation.kind() != Relation.Kind.WAR)
                .map(relation -> with(reader, relation.kind(), groups.sideName(relation.other(side))))
                .sorted()
                .collect(Collectors.joining(", "));
    }

    private static String with(PlayerId reader, Relation.Kind kind, String name) {
        return switch (kind) {
            case ALLY ->
                Refusals.said(
                        reader,
                        Text.key("helixcore.diplomacy.alliance_with", "alliance with {name}")
                                .with("name", name));
            case PARTNER ->
                Refusals.said(
                        reader,
                        Text.key("helixcore.diplomacy.partnership_with", "partnership with {name}")
                                .with("name", name));
            case RIVAL ->
                Refusals.said(
                        reader,
                        Text.key("helixcore.diplomacy.rivalry_with", "rivalry with {name}")
                                .with("name", name));
            case WAR ->
                Refusals.said(
                        reader,
                        Text.key("helixcore.diplomacy.war_with", "war with {name}")
                                .with("name", name));
        };
    }

    public String quit(PlayerId player, String groupId) {
        Result<Faction> done = factions.leave(player, groupId);
        return done.isSuccess()
                ? say(
                        player,
                        Text.key("helixcore.command.faction_left", "{name} left {faction}.")
                                .with(
                                        "name",
                                        name(groupId),
                                        "faction",
                                        done.value().name()))
                : refused(player, done.error());
    }

    public String remove(PlayerId player, String groupName) {
        String other = member(player, groupName);
        Result<Faction> done = factions.remove(player, groups.selectedId(player), other);
        return done.isSuccess()
                ? say(
                        player,
                        Text.key("helixcore.command.faction_out", "{name} is out of {faction}.")
                                .with(
                                        "name",
                                        name(other),
                                        "faction",
                                        done.value().name()))
                : refused(player, done.error());
    }

    public String lead(PlayerId player, String groupName) {
        String other = member(player, groupName);
        Result<Faction> done = factions.lead(player, groups.selectedId(player), other);
        return done.isSuccess()
                ? say(
                        player,
                        Text.key("helixcore.command.faction_leads", "{name} leads {faction} now.")
                                .with(
                                        "name",
                                        name(other),
                                        "faction",
                                        done.value().name()))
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
        String what = ending(admin, faction.get());
        return confirmations.confirmed(admin, "end " + faction.get().id() + " " + what)
                ? end(admin, faction.get())
                : say(
                                admin,
                                Text.key("helixcore.command.faction_ending", "Ending {faction}: {what}")
                                        .with("faction", faction.get().name(), "what", what))
                        + " " + again(admin);
    }

    /** What an admin ending it does, for before it is done. */
    public String ending(PlayerId reader, Faction faction) {
        String wars = groups.wars().stream()
                .filter(war -> war.has(faction.id()))
                .map(war -> Refusals.said(
                        reader,
                        Text.key("helixcore.diplomacy.its_war_with", "its war with {name}")
                                .with("name", groups.sideName(war.other(faction.id())))))
                .collect(Collectors.joining(", "));
        String others = with(reader, faction.lead());
        String first = wars.isEmpty()
                ? Refusals.said(reader, Text.key("helixcore.diplomacy.no_wars", "It has no wars."))
                : Refusals.said(
                        reader,
                        Text.key("helixcore.diplomacy.this_ends", "This ends {list}.")
                                .with("list", wars));
        return first + " "
                + (others.isEmpty()
                        ? Refusals.said(
                                reader, Text.key("helixcore.diplomacy.others_end", "Its other relationships end too."))
                        : Refusals.said(
                                reader,
                                Text.key("helixcore.diplomacy.these_end", "These end too: {list}.")
                                        .with("list", others)));
    }

    public String end(PlayerId admin, Faction faction) {
        Result<Faction> done = factions.end(faction.id());
        return done.isSuccess()
                ? say(
                        admin,
                        Text.key("helixcore.command.faction_ended", "{faction} has ended.")
                                .with("faction", faction.name()))
                : refused(admin, done.error());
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
                .orElseGet(() -> notIn(player, groupName));
    }

    public String hide(PlayerId player, Group group, boolean hidden) {
        Result<Group> done = groups.hide(player, group.id(), hidden);
        if (!done.isSuccess()) {
            return refused(player, done.error());
        }
        return hidden
                ? say(
                        player,
                        Text.key("helixcore.command.hidden_now", "Nobody outside {name} can see that you are in it.")
                                .with("name", group.name()))
                : say(
                        player,
                        Text.key("helixcore.command.shown_now", "Everybody can see that you are in {name} now.")
                                .with("name", group.name()));
    }

    /** Makes the group the player's main one; asks first when they hide being in it, as that shows it. */
    public String main(PlayerId player, String groupName) {
        Optional<Group> group = groups.named(player, groupName);
        if (group.isEmpty()) {
            return notIn(player, groupName);
        }
        if (group.get().hidden().contains(player.value())
                && !confirmations.confirmed(player, "main " + group.get().id())) {
            return showing(player, group.get()) + " " + again(player);
        }
        Result<Group> done = groups.main(player, group.get().id());
        return done.isSuccess()
                ? say(
                        player,
                        Text.key("helixcore.command.main_now", "{name} is your main group now.")
                                .with("name", done.value().name()))
                : refused(player, done.error());
    }

    /** The warning before a hidden group becomes the main one. */
    public static String showing(PlayerId reader, Group group) {
        return Refusals.said(
                reader,
                Text.key(
                                "helixcore.diplomacy.showing",
                                "A main group is never hidden: everybody will see that you are in {name}.")
                        .with("name", group.name()));
    }

    private String notIn(PlayerId player, String groupName) {
        return say(
                player,
                Text.key("helixcore.command.not_in", "You are in no group called {group}.")
                        .with("group", groupName));
    }

    private String say(PlayerId player, Text text) {
        return words.apply(player, text);
    }

    private String again(PlayerId player) {
        return say(
                player,
                Text.key("helixcore.creature.again", "Use the command again within {seconds} seconds to do it.")
                        .with("seconds", CONFIRM_SECONDS));
    }

    /** Why the player was refused, in their language. */
    public String refused(PlayerId player, Error error) {
        return words.apply(player, error.message());
    }

    private String name(String groupId) {
        return groups.find(groupId).map(Group::name).orElse("");
    }
}
