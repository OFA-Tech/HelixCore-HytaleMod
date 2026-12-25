package net.ofatech.helixcore.application.group;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.Confirmations;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.HarmRule;
import net.ofatech.helixcore.domain.model.group.Relation;

/**
 * What the commands about relationships and war do: from the group the player selected to the main group of the other
 * player, unless another of theirs is named or one of theirs made the offer. The answers name both groups.
 */
public final class DiplomacyCommands {

    private static final long CONFIRM_SECONDS = 30;

    /** A war somebody was told about and has not declared yet, and until which second they can. */
    private record Asked(String mine, String theirs, String what, long until) {}

    private final GroupService groups;
    private final Predicate<PlayerId> pvp;
    private final Clock clock;
    private volatile BiFunction<PlayerId, Text, String> words = (player, text) -> text.fallbackText();
    private volatile BinaryOperator<String> warCost = (mine, theirs) -> "";
    private final Map<PlayerId, Asked> asked = new ConcurrentHashMap<>();
    private final Confirmations confirmations;
    private volatile BiFunction<PlayerId, String, String> disbanding = (player, groupId) -> "";
    private volatile BiFunction<PlayerId, Group, String> leaving = (player, group) -> "";
    /** The wars each admin was last shown, in the order of their numbers. */
    private final Map<PlayerId, List<Relation>> shown = new ConcurrentHashMap<>();

    /**
     * @param pvp whether players can hurt each other in the world a player is in
     */
    public DiplomacyCommands(GroupService groups, Predicate<PlayerId> pvp, Clock clock) {
        this.groups = groups;
        this.pvp = pvp;
        this.clock = clock;
        confirmations = new Confirmations(clock);
    }

    /**
     * @param translator says a refusal in a player's language
     */
    public void words(BiFunction<PlayerId, Text, String> translator) {
        words = translator;
    }

    /**
     * @param cost tells what else a war of the first group against the second would break, by their ids
     */
    public void warCost(BinaryOperator<String> cost) {
        warCost = cost;
    }

    /**
     * @param ends tells what else disbanding a group ends, by its id
     * @param costs tells what a player loses by leaving a group
     */
    public void stakes(BiFunction<PlayerId, String, String> ends, BiFunction<PlayerId, Group, String> costs) {
        disbanding = ends;
        leaving = costs;
    }

    /** Leaves the selected group; asks first. */
    public String leave(PlayerId player) {
        Optional<Group> mine = groups.selected(player);
        String id = mine.map(Group::id).orElse("");
        if (mine.isPresent()) {
            String warning = say(
                            player,
                            Text.key("helixcore.group.ask_leave", "You leave {group}.")
                                    .with("group", mine.get().name()))
                    + leaving.apply(player, mine.get());
            if (!confirmations.confirmed(player, "leave|" + id + "|" + warning)) {
                return warning + " " + again(player);
            }
        }
        Result<Group> left = groups.leave(player, id);
        return left.isSuccess()
                ? say(
                        player,
                        Text.key("helixcore.group.left", "You left {group}.")
                                .with("group", left.value().name()))
                : say(player, left.error().message());
    }

    /** Ends the selected group; asks first. */
    public String disband(PlayerId player) {
        Optional<Group> mine = groups.selected(player);
        String id = mine.map(Group::id).orElse("");
        if (mine.filter(group -> group.owner().equals(player.value())).isPresent()) {
            String warning = say(
                            player,
                            Text.key("helixcore.group.ask_disband", "Disbanding {group} ends it for every member.")
                                    .with("group", mine.get().name()))
                    + disbanding.apply(player, id);
            if (!confirmations.confirmed(player, "disband|" + id + "|" + warning)) {
                return warning + " " + again(player);
            }
        }
        Result<Group> ended = groups.disband(player, id);
        return ended.isSuccess()
                ? say(
                        player,
                        Text.key("helixcore.group.disbanded", "{group} is no more.")
                                .with("group", ended.value().name()))
                : say(player, ended.error().message());
    }

    private String say(PlayerId player, Text text) {
        return words.apply(player, text);
    }

    private String again(PlayerId player) {
        return say(
                player,
                Text.key("helixcore.creature.again", "Use the command again within {seconds} seconds to do it.")
                        .with("seconds", Confirmations.SECONDS));
    }

    // What to say before ending something with another group; empty when it goes on at once.
    private Optional<String> ask(PlayerId player, String mine, Group theirs, Relation.Kind only) {
        Result<String> ends = groups.ending(player, mine, theirs.id(), only);
        // Nothing to lose, or a refusal: the command itself says it.
        if (!ends.isSuccess() || ends.value().isEmpty()) {
            return Optional.empty();
        }
        Text text = switch (ends.value().split(" ", 2)[0]) {
            case "PARTNER" ->
                Text.key(
                        "helixcore.group.ask_partner",
                        "Ending your partnership with {name} stops everything you share with each other.");
            case "ALLY" ->
                Text.key(
                        "helixcore.group.ask_ally",
                        "Ending your alliance with {name} takes away the protection allies give each other.");
            case "RIVAL" -> Text.key("helixcore.group.ask_rival", "Your rivalry with {name} ends.");
            default -> Text.key("helixcore.group.ask_offer", "What you offered {name} is taken back.");
        };
        String warning = say(player, text.with("name", theirs.name()));
        return confirmations.confirmed(player, mine + " " + theirs.id() + " " + ends.value())
                ? Optional.empty()
                : Optional.of(warning + " " + again(player));
    }

    /** Declares a rivalry; the parameters of this and the next two are those of {@link #ally}. */
    public String rival(PlayerId player, PlayerId other, String otherName, String named) {
        return withTarget(player, other, otherName, named, theirs -> {
            String mine = groups.selectedId(player);
            Result<Relation> done = groups.rival(player, mine, theirs.id());
            return done.isSuccess()
                    ? say(
                            player,
                            Text.key("helixcore.command.rival_now", "{name} is a rival of {mine} now.")
                                    .with("name", theirs.name(), "mine", name(mine)))
                    : refused(player, mine, theirs, done.error());
        });
    }

    /** Ends a partnership, an alliance or the group's own rivalry, or takes back what it offered. */
    public String neutral(PlayerId player, PlayerId other, String otherName, String named) {
        return withTarget(player, other, otherName, named, theirs -> {
            String mine = groups.selectedId(player);
            String both = say(
                    player,
                    Text.key("helixcore.command.both", "{a} and {b}").with("a", name(mine), "b", theirs.name()));
            Optional<String> asks = ask(player, mine, theirs, null);
            if (asks.isPresent()) {
                return asks.get();
            }
            if (relation(mine, theirs.id()).isPresent()) {
                Result<Relation> ended = groups.end(player, mine, theirs.id());
                return ended.isSuccess()
                        ? say(
                                player,
                                Text.key("helixcore.command.neutral_now", "{both} are neutral now.")
                                        .with("both", both))
                        : refused(player, mine, theirs, ended.error());
            }
            Result<Boolean> offered = groups.withdraw(player, mine, theirs.id());
            if (!offered.isSuccess()) {
                return refused(player, mine, theirs, offered.error());
            }
            return offered.value()
                    ? say(
                            player,
                            Text.key("helixcore.command.offer_back", "What {mine} offered {name} is taken back.")
                                    .with("mine", name(mine), "name", theirs.name()))
                    : say(
                            player,
                            Text.key("helixcore.command.neutral_already", "{both} are neutral already.")
                                    .with("both", both));
        });
    }

    /** Says what a war would do; asked again for the same groups within 30 seconds, declares it. */
    public String war(PlayerId player, PlayerId other, String otherName, String named) {
        return withTarget(player, other, otherName, named, theirs -> {
            String mine = groups.selectedId(player);
            Asked before = asked.remove(player);
            Result<Group> may = groups.mayDeclare(player, mine, theirs.id());
            if (!may.isSuccess()) {
                return refused(player, mine, theirs, may.error());
            }
            String ends = relation(mine, theirs.id())
                    .map(Relation::kind)
                    .map(kind -> switch (kind) {
                        case ALLY ->
                            " "
                                    + say(
                                            player,
                                            Text.key(
                                                    "helixcore.command.alliance_ends", "Their alliance ends at once."));
                        case PARTNER ->
                            " "
                                    + say(
                                            player,
                                            Text.key(
                                                    "helixcore.command.partnership_ends",
                                                    "Their partnership ends at once."));
                        case RIVAL, WAR -> "";
                    })
                    .orElse("");
            String who = say(
                    player,
                    Text.key("helixcore.command.who_against", "{name} against {other}")
                            .with("name", side(mine), "other", side(theirs.id())));
            String does = ends + warCost.apply(mine, theirs.id())
                    + " "
                    + say(
                            player,
                            Text.key(
                                    "helixcore.command.war_locks",
                                    "Until the war ends, nobody in either group can change their main group."))
                    + (pvp.test(player)
                            ? ""
                            : " "
                                    + say(
                                            player,
                                            Text.key(
                                                    "helixcore.command.war_no_pvp",
                                                    "PvP is off in this world, so nobody can be hurt here even at war.")));
            // Compared without the time until the fighting, which moves by itself.
            String what = who + does;
            if (before != null
                    && before.mine().equals(mine)
                    && before.theirs().equals(theirs.id())
                    && before.what().equals(what)
                    && now() <= before.until()) {
                Result<Relation> war = groups.war(player, mine, theirs.id());
                return war.isSuccess()
                        ? say(
                                player,
                                Text.key(
                                                "helixcore.command.war_declared",
                                                "{mine} declared war on {name}. The fighting starts {when}.")
                                        .with(
                                                "mine",
                                                name(mine),
                                                "name",
                                                theirs.name(),
                                                "when",
                                                when(player, war.value().fightsFrom())))
                        : refused(player, mine, theirs, war.error());
            }
            asked.put(player, new Asked(mine, theirs.id(), what, now() + CONFIRM_SECONDS));
            long fightsFrom = now() + Duration.ofHours(groups.warningHours()).toSeconds();
            return say(
                            player,
                            Text.key("helixcore.command.war_of", "War of {who}: the fighting starts {when}.")
                                    .with("who", who, "when", when(player, fightsFrom)))
                    + does + " "
                    + say(
                            player,
                            Text.key(
                                            "helixcore.command.war_again",
                                            "Use the command again within {seconds} seconds to declare it.")
                                    .with("seconds", CONFIRM_SECONDS));
        });
    }

    /** Tells which rule decides whether the two players can hurt each other. */
    public String why(PlayerId player, PlayerId other, String otherName) {
        return say(
                        player,
                        Text.key("helixcore.command.you_against", "You against {name}: {rule}")
                                .with("name", otherName, "rule", said(player, groups.harm(player, other))))
                + " "
                + say(
                        player,
                        Text.key("helixcore.command.against_you", "{name} against you: {rule}")
                                .with("name", otherName, "rule", said(player, groups.harm(other, player))))
                + (pvp.test(player)
                        ? ""
                        : " " + say(player, Text.key("helixcore.command.no_pvp", "PvP is off in this world.")));
    }

    private String said(PlayerId player, HarmRule rule) {
        return switch (rule) {
            case WAR ->
                say(
                        player,
                        Text.key(
                                "helixcore.command.harm_war",
                                "your main groups are at war, so no group protects anyone."));
            case SHARED_GROUP -> say(player, Text.key("helixcore.command.harm_group", "no harm, you share a group."));
            case SHARED_FACTION ->
                say(
                        player,
                        Text.key("helixcore.command.harm_faction", "no harm, your groups are in the same faction."));
            case ALLIED ->
                say(player, Text.key("helixcore.command.harm_allied", "no harm, your main groups are allied."));
            case SERVER_RULES ->
                say(
                        player,
                        Text.key("helixcore.command.harm_server", "groups have no say, the server's rules decide."));
        };
    }

    /** Lists every war with a number, for {@link #endWar}. */
    public String wars(PlayerId admin) {
        List<Relation> wars = groups.wars();
        shown.put(admin, wars);
        StringBuilder list = new StringBuilder();
        for (Relation war : wars) {
            list.append(list.isEmpty() ? "" : "\n")
                    .append(wars.indexOf(war) + 1)
                    .append(". ")
                    .append(sides(admin, war))
                    .append(", ")
                    .append(state(admin, war));
        }
        return wars.isEmpty()
                ? say(admin, Text.key("helixcore.command.no_wars", "There are no wars."))
                : list.toString();
    }

    /**
     * @param number a war's number in the list this admin was last shown
     */
    public String endWar(PlayerId admin, String number) {
        List<Relation> wars = shown.getOrDefault(admin, List.of());
        int index;
        try {
            index = Integer.parseInt(number) - 1;
        } catch (NumberFormatException e) {
            index = -1;
        }
        if (index < 0 || index >= wars.size()) {
            return say(
                    admin,
                    Text.key(
                                    "helixcore.command.no_war",
                                    "There is no war {number} in the list you were shown. Use /hx-wars.")
                            .with("number", number));
        }
        return endWar(admin, wars.get(index));
    }

    /** Ends that war at once. */
    public String endWar(PlayerId admin, Relation war) {
        String sides = sides(admin, war);
        return groups.endWarByAdmin(war.id()).isSuccess()
                ? say(
                        admin,
                        Text.key("helixcore.command.war_over", "The war of {sides} is over.")
                                .with("sides", sides))
                : say(admin, Text.key("helixcore.command.war_over_already", "That war is over already."));
    }

    /** Such as "fighting" or "in 5 hours". */
    public String state(PlayerId reader, Relation war) {
        return war.fighting(now())
                ? Refusals.said(reader, Text.key("helixcore.diplomacy.fighting", "fighting"))
                : when(reader, war.fightsFrom());
    }

    /** Such as "Ana Clan against Bo Clan". */
    public String sides(PlayerId reader, Relation war) {
        return Refusals.said(
                reader,
                Text.key("helixcore.diplomacy.against", "{name} against {other}")
                        .with("name", groups.sideName(war.by()), "other", groups.sideName(war.other(war.by()))));
    }

    private String when(PlayerId reader, long second) {
        long hours = groups.hoursUntil(second);
        return hours < 1
                ? Refusals.said(reader, Text.key("helixcore.diplomacy.at_once", "at once"))
                : hours == 1
                        ? Refusals.said(reader, Text.key("helixcore.diplomacy.in_hour", "in 1 hour"))
                        : Refusals.said(
                                reader,
                                Text.key("helixcore.diplomacy.in_hours", "in {number} hours")
                                        .with("number", hours));
    }

    static String starting(long hours) {
        return hours < 1 ? "at once" : hours == 1 ? "in 1 hour" : "in " + hours + " hours";
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }

    private Optional<Relation> relation(String mine, String theirs) {
        return groups.between(mine, theirs);
    }

    /**
     * Does something with a group of another player, or says that there is none.
     *
     * @param named the name of the group; blank for the player's main one
     */
    public String withTarget(
            PlayerId player, PlayerId other, String otherName, String named, Function<Group, String> then) {
        return target(player, other, named).map(then).orElseGet(() -> noTarget(player, other, otherName, named));
    }

    private String refused(PlayerId player, String mine, Group theirs, Error error) {
        String why = words.apply(player, error.message());
        return name(mine).isEmpty()
                ? why
                : say(
                                player,
                                Text.key("helixcore.command.both", "{a} and {b}")
                                        .with("a", name(mine), "b", theirs.name()))
                        + ": " + why;
    }
    /**
     * Accepts the offer the selected group has from a group of the other player; without one, makes an offer.
     *
     * @param otherName the other player's name, for the answer
     * @param named the name of the other player's group; blank for their main one
     * @return what to tell the player
     */
    public String ally(PlayerId player, PlayerId other, String otherName, String named) {
        return offer(player, other, otherName, named, Relation.Kind.ALLY);
    }

    /** {@link #ally} for a partnership. */
    public String partner(PlayerId player, PlayerId other, String otherName, String named) {
        return offer(player, other, otherName, named, Relation.Kind.PARTNER);
    }

    /** {@link #ally} for peace. */
    public String peace(PlayerId player, PlayerId other, String otherName, String named) {
        return offer(player, other, otherName, named, Relation.Kind.WAR);
    }

    private String offered(PlayerId player, Relation.Kind kind) {
        return switch (kind) {
            case ALLY -> say(player, Text.key("helixcore.command.an_alliance", "an alliance"));
            case PARTNER -> say(player, Text.key("helixcore.command.a_partnership", "a partnership"));
            case RIVAL, WAR -> say(player, Text.key("helixcore.command.peace", "peace"));
        };
    }

    private String together(PlayerId player, Relation.Kind kind, String both) {
        return switch (kind) {
            case ALLY ->
                say(
                        player,
                        Text.key("helixcore.command.allies_now", "{both} are allies now.")
                                .with("both", both));
            case PARTNER ->
                say(
                        player,
                        Text.key("helixcore.command.partners_now", "{both} are partners now.")
                                .with("both", both));
            case RIVAL, WAR ->
                say(
                        player,
                        Text.key("helixcore.command.at_peace_now", "{both} are at peace now.")
                                .with("both", both));
        };
    }

    private String offer(PlayerId player, PlayerId other, String otherName, String named, Relation.Kind kind) {
        String mine = groups.selectedId(player);
        List<Group> offered = groups.offers(player, mine).stream()
                .filter(offer -> offer.kind() == kind)
                .flatMap(offer -> groups.groupsOf(offer.from()).stream())
                .filter(group -> group.ranks().containsKey(other.value()) && group.shows(other.value(), player.value()))
                .filter(group -> named.isBlank() || group.isCalled(named))
                .toList();
        if (named.isBlank()
                && offered.stream()
                                .map(group -> groups.sideId(group.id()))
                                .distinct()
                                .count()
                        > 1) {
            return say(
                    player,
                    Text.key(
                                    "helixcore.command.offers_several",
                                    "{name} offers {mine} {what} from several groups: {groups}. Add --group=<name> to choose one.")
                            .with(
                                    "name",
                                    otherName,
                                    "mine",
                                    name(mine),
                                    "what",
                                    offered(player, kind),
                                    "groups",
                                    offered.stream().map(Group::name).collect(Collectors.joining(", "))));
        }
        Optional<Group> theirs = offered.isEmpty() ? target(player, other, named) : Optional.of(offered.getFirst());
        if (theirs.isEmpty()) {
            return noTarget(player, other, otherName, named);
        }
        Result<Relation.Offer> done = kind == Relation.Kind.WAR
                ? groups.peace(player, mine, theirs.get().id())
                : groups.offer(player, mine, theirs.get().id(), kind);
        if (!done.isSuccess()) {
            return kind == Relation.Kind.ALLY
                    ? words.apply(player, done.error().message())
                    : refused(player, mine, theirs.get(), done.error());
        }
        String theirName = theirs.get().name();
        return done.value().accepted()
                ? together(
                        player,
                        kind,
                        say(
                                player,
                                Text.key("helixcore.command.both", "{a} and {b}")
                                        .with("a", name(mine), "b", theirName)))
                : say(
                        player,
                        Text.key(
                                        "helixcore.command.offered",
                                        "Offered {what} from {mine} to {name}. Its owner has to accept.")
                                .with("what", offered(player, kind), "mine", name(mine), "name", theirName));
    }

    /** Ends an alliance or takes an offer back; the parameters are those of {@link #ally}. */
    public String unally(PlayerId player, PlayerId other, String otherName, String named) {
        Optional<Group> theirs = target(player, other, named);
        if (theirs.isEmpty()) {
            return noTarget(player, other, otherName, named);
        }
        String mine = groups.selectedId(player);
        Optional<String> asks = ask(player, mine, theirs.get(), Relation.Kind.ALLY);
        if (asks.isPresent()) {
            return asks.get();
        }
        boolean allied = allied(mine, theirs.get().id());
        Result<Group> done = groups.unally(player, mine, theirs.get().id());
        if (!done.isSuccess()) {
            return words.apply(player, done.error().message());
        }
        String both = say(
                player,
                Text.key("helixcore.command.both", "{a} and {b}")
                        .with("a", name(mine), "b", done.value().name()));
        return allied
                ? say(
                        player,
                        Text.key("helixcore.command.no_longer_allies", "{both} are no longer allies.")
                                .with("both", both))
                : say(
                        player,
                        Text.key(
                                        "helixcore.command.were_not_allies",
                                        "{both} were not allies. An offer from {mine} is taken back.")
                                .with("both", both, "mine", name(mine)));
    }

    private boolean allied(String groupId, String other) {
        return groups.between(groupId, other)
                .filter(relation -> relation.kind() == Relation.Kind.ALLY)
                .isPresent();
    }

    private Optional<Group> target(PlayerId player, PlayerId other, String named) {
        // Only what the player may see, so a hidden group answers like one that is not there.
        return named.isBlank()
                ? groups.of(other)
                : groups.visible(player, other).stream()
                        .filter(group -> group.isCalled(named))
                        .findFirst();
    }

    private String noTarget(PlayerId player, PlayerId other, String otherName, String named) {
        if (named.isBlank() && !groups.visible(player, other).isEmpty()) {
            return say(
                    player,
                    Text.key(
                                    "helixcore.command.no_main_group",
                                    "{name} has no main group now. Add --group=<name> to name one of their groups.")
                            .with("name", otherName));
        }
        return named.isBlank()
                ? say(
                        player,
                        Text.key("helixcore.command.in_no_group", "{name} is in no group.")
                                .with("name", otherName))
                : say(
                        player,
                        Text.key("helixcore.command.no_group_called", "{name} is in no group called {group}.")
                                .with("name", otherName, "group", named));
    }

    // A faction is named with its groups, so that one more of them is seen.
    private String side(String groupId) {
        List<Group> all = groups.groupsOf(groups.sideId(groupId));
        return all.size() < 2
                ? name(groupId)
                : groups.sideName(groups.sideId(groupId)) + " ("
                        + all.stream().map(Group::name).sorted().collect(Collectors.joining(", ")) + ")";
    }

    private String name(String groupId) {
        return groups.find(groupId).map(Group::name).orElse("");
    }
}
