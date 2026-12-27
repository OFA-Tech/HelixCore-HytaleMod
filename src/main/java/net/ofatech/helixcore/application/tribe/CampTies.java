package net.ofatech.helixcore.application.tribe;

import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.TribesApi;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Standing;
import net.ofatech.helixcore.domain.model.tribe.Bush;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.TreeScan;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.PlayerItems;

/** The ties between groups and the camps they befriend. */
public final class CampTies {

    /** How many berries a tie costs; they go into the camp's store. */
    static final int PRICE = 20;

    /** How much wood a camp sells at once, a berry a trunk, and how much it keeps for its own huts. */
    static final int LOT = 10;

    private static final int KEPT = 100;

    private static final int NEAR = 400;
    private static final int SHOWN = 4;

    private final BiFunction<UUID, Function<Camp, Text>, Optional<Text>> change;
    private final CampStore camps;
    private final GroupService groups;
    private final PlayerItems items;
    // Whether a group may take this many more creatures.
    private final BiPredicate<String, Integer> room;
    private final IntSupplier perGroup;
    private final CampRule rules;
    private final InstantSource time;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param change changes one camp with nothing else changing any camp, as {@link CampDriver#change} does
     */
    public CampTies(
            BiFunction<UUID, Function<Camp, Text>, Optional<Text>> change,
            CampStore camps,
            GroupService groups,
            PlayerItems items,
            BiPredicate<String, Integer> room,
            IntSupplier perGroup,
            CampRule rules,
            InstantSource time,
            BiConsumer<String, Throwable> errors) {
        this.change = change;
        this.camps = camps;
        this.groups = groups;
        this.items = items;
        this.room = room;
        this.perGroup = perGroup;
        this.rules = rules;
        this.time = time;
        this.errors = errors;
    }

    /** The player's chosen group befriends the camp they stand in. */
    public Text befriend(PlayerId player, Optional<Home.Spot> at) {
        String group = groups.selectedId(player);
        if (group.isEmpty()) {
            return Text.key("helixcore.tribe.tie_no_group", "You are in no group.");
        }
        if (!groups.may(player, group, Group.Permission.CREATURES)) {
            return noRight();
        }
        Optional<Camp> here = here(at);
        if (here.isEmpty()) {
            return noCamp();
        }
        return pay(player, group, here.get(), new boolean[1]);
    }

    /** As {@link #befriend(PlayerId, Optional)}, for a camp named by its id, wherever the player is. */
    public boolean befriend(PlayerId player, UUID camp) {
        String group = groups.selectedId(player);
        boolean[] tied = {false};
        if (!group.isEmpty() && groups.may(player, group, Group.Permission.CREATURES)) {
            find(camp).ifPresent(found -> pay(player, group, found, tied));
        }
        return tied[0];
    }

    /** The card's button: only while the player still stands in the camp the card showed. */
    Text befriendShown(PlayerId player, UUID shown, Optional<Home.Spot> at) {
        return here(at).filter(camp -> camp.id().equals(shown)).isPresent() ? befriend(player, at) : noCamp();
    }

    private Text pay(PlayerId player, String group, Camp found, boolean[] tied) {
        Optional<Text> refused = refusal(player, group, found);
        if (refused.isPresent()) {
            return refused.get();
        }
        // Outside the camps' lock: taking waits for the player's world, whose thread runs the camps.
        List<ItemCost> price = List.of(new ItemCost(Bush.BERRY.food(), PRICE));
        if (!items.take(player, Bush.BERRY.food(), PRICE)) {
            return Text.key("helixcore.tribe.tie_berries", "You need {count} berries.")
                    .with("count", PRICE);
        }
        Text said;
        try {
            said = change.apply(found.id(), camp -> {
                        Optional<Text> late = refusal(player, group, camp);
                        if (late.isPresent()) {
                            return late.get();
                        }
                        Camp next = camp.tied(new Camp.Tie(
                                        group, player.value(), time.instant().toEpochMilli()))
                                .with(Map.of(Bush.BERRY.food(), PRICE));
                        tied[0] = camps.save(next);
                        return tied[0]
                                ? Text.key("helixcore.tribe.tie_done", "Your group has befriended this camp.")
                                : unsaved();
                    })
                    .orElseGet(CampTies::gone);
        } finally {
            if (!tied[0] && !items.giveAll(player, price).isEmpty()) {
                errors.accept(
                        "Could not give " + PRICE + " " + Bush.BERRY.food() + " back to " + player.value()
                                + " after a camp was not befriended",
                        null);
            }
        }
        return said;
    }

    /** The card's button: the tied group buys wood, while the player stands in the camp the card showed. */
    Text buy(PlayerId player, UUID shown, Optional<Home.Spot> at) {
        return here(at).filter(camp -> camp.id().equals(shown))
                .map(camp -> sell(player, camp, new boolean[1]))
                .orElseGet(CampTies::noCamp);
    }

    /** As {@link #buy}, for a camp named by its id, wherever the player is. */
    public boolean buyWood(PlayerId player, UUID camp) {
        boolean[] sold = {false};
        find(camp).ifPresent(found -> sell(player, found, sold));
        return sold[0];
    }

    private Text sell(PlayerId player, Camp found, boolean[] sold) {
        Optional<Text> refused = saleRefusal(player, found);
        if (refused.isPresent()) {
            return refused.get();
        }
        String food = Bush.BERRY.food();
        if (!items.take(player, food, LOT)) {
            return Text.key("helixcore.tribe.tie_berries", "You need {count} berries.")
                    .with("count", LOT);
        }
        List<ItemCost> lot = new ArrayList<>();
        Text said;
        try {
            said = change.apply(found.id(), camp -> {
                        Optional<Text> late = saleRefusal(player, camp);
                        if (late.isPresent()) {
                            return late.get();
                        }
                        Map<String, Integer> moved = new HashMap<>();
                        moved.put(food, LOT);
                        for (var held : new TreeMap<>(camp.store()).entrySet()) {
                            int some = Math.min(held.getValue(), LOT - lot.size());
                            if (TreeScan.isTrunk(held.getKey()) && some > 0) {
                                moved.put(held.getKey(), -some);
                                // One by one, so that a bag takes as much as it has room for.
                                lot.addAll(Collections.nCopies(some, new ItemCost(held.getKey(), 1)));
                            }
                        }
                        sold[0] = camps.save(camp.with(moved));
                        return sold[0] ? null : unsaved();
                    })
                    .orElse(null);
        } finally {
            if (!sold[0]) {
                refund(player, LOT);
            }
        }
        if (!sold[0]) {
            return said == null ? gone() : said;
        }
        List<ItemCost> left = items.giveAll(player, lot);
        if (left.isEmpty()) {
            return Text.key("helixcore.tribe.trade_done", "You bought {count} wood.")
                    .with("count", LOT);
        }
        putBack(player, found.id(), left);
        return Text.key(
                        "helixcore.tribe.trade_part",
                        "You bought {count} wood; the rest did not fit, and its berries came back.")
                .with("count", LOT - left.size());
    }

    // Wood the buyer had no room for, and a berry for each trunk of it.
    private void putBack(PlayerId player, UUID id, List<ItemCost> left) {
        boolean[] saved = {false};
        change.apply(id, camp -> {
            Map<String, Integer> moved = new HashMap<>();
            moved.put(Bush.BERRY.food(), -left.size());
            left.forEach(one -> moved.merge(one.itemId(), one.count(), Integer::sum));
            saved[0] = camps.save(camp.with(moved));
            return null;
        });
        if (saved[0]) {
            refund(player, left.size());
        } else {
            errors.accept("Could not take back " + left.size() + " wood " + player.value() + " had no room for", null);
        }
    }

    private void refund(PlayerId player, int berries) {
        if (!items.giveAll(player, List.of(new ItemCost(Bush.BERRY.food(), berries)))
                .isEmpty()) {
            errors.accept(
                    "Could not give " + berries + " " + Bush.BERRY.food() + " back to " + player.value()
                            + " after a camp did not sell",
                    null);
        }
    }

    private Optional<Text> saleRefusal(PlayerId player, Camp camp) {
        Optional<Group> friend = holder(camp).filter(group -> has(group, player));
        if (friend.isEmpty()) {
            return Optional.of(notYours());
        }
        if (!groups.may(player, friend.get().id(), Group.Permission.CREATURES)) {
            return Optional.of(noRight());
        }
        if (camp.state() != Camp.State.RUNNING) {
            return Optional.of(Text.key("helixcore.tribe.trade_stopped", "The camp is not working now."));
        }
        int trunks = camp.store().entrySet().stream()
                .filter(held -> TreeScan.isTrunk(held.getKey()))
                .mapToInt(Map.Entry::getValue)
                .sum();
        if (trunks < KEPT + LOT) {
            return Optional.of(Text.key("helixcore.tribe.trade_no_wood", "The camp has no wood to spare."));
        }
        if (camp.store().getOrDefault(Bush.BERRY.food(), 0) + LOT > Camp.STORE_EACH) {
            return Optional.of(Text.key("helixcore.tribe.trade_no_room", "The camp has no room for more berries."));
        }
        return Optional.empty();
    }

    /** Ends the tie between the chosen group and the camp the player stands in, or its only camp. */
    public Text part(PlayerId player, Optional<Home.Spot> at) {
        String group = groups.selectedId(player);
        if (group.isEmpty()) {
            return Text.key("helixcore.tribe.tie_no_group", "You are in no group.");
        }
        if (!groups.may(player, group, Group.Permission.CREATURES)) {
            return noRight();
        }
        List<Camp> ours = camps.load().stream().filter(camp -> of(camp, group)).toList();
        Optional<Camp> chosen = here(at).filter(camp -> of(camp, group))
                .or(() -> ours.size() == 1 ? Optional.of(ours.getFirst()) : Optional.empty());
        if (chosen.isEmpty()) {
            return ours.isEmpty()
                    ? Text.key("helixcore.tribe.tie_none", "Your group has befriended no camp.")
                    : Text.key("helixcore.tribe.tie_stand", "Stand in the camp your group is to part from.");
        }
        return change.apply(chosen.get().id(), camp -> {
                    if (!of(camp, group)) {
                        return gone();
                    }
                    return camps.save(camp.tied(null))
                            ? Text.key("helixcore.tribe.tie_parted", "Your group and the camp have parted.")
                            : unsaved();
                })
                .orElseGet(CampTies::gone);
    }

    /** Ends the tie of this camp, if it is to one of the player's groups. */
    Text partShown(PlayerId player, UUID camp) {
        return part(player, camp, new boolean[1]);
    }

    /** As {@link #part(PlayerId, Optional)}, for a camp named by its id. */
    public boolean part(PlayerId player, UUID camp) {
        boolean[] parted = {false};
        part(player, camp, parted);
        return parted[0];
    }

    private Text part(PlayerId player, UUID id, boolean[] parted) {
        return change.apply(id, camp -> {
                    Optional<Group> group = holder(camp).filter(found -> has(found, player));
                    if (group.isEmpty()) {
                        return notYours();
                    }
                    if (!groups.may(player, group.get().id(), Group.Permission.CREATURES)) {
                        return noRight();
                    }
                    parted[0] = camps.save(camp.tied(null));
                    return parted[0]
                            ? Text.key("helixcore.tribe.tie_parted", "Your group and the camp have parted.")
                            : unsaved();
                })
                .orElseGet(CampTies::gone);
    }

    /** As {@link #neighbours(PlayerId, Camp)}, for a camp named by its id. */
    List<TribesApi.Neighbour> neighbours(PlayerId player, UUID camp) {
        return find(camp).map(found -> neighbours(player, found)).orElseGet(List::of);
    }

    /** The camps this group has befriended. */
    public List<Camp> of(String group) {
        return camps.load().stream()
                .filter(camp -> camp.state() != Camp.State.REMOVING && of(camp, group) && !groups.gone(group))
                .toList();
    }

    /** The camp a group of the player's has befriended; their chosen group's first. */
    Optional<Camp> mine(PlayerId player) {
        String chosen = groups.selectedId(player);
        return of(chosen).stream()
                .findFirst()
                .or(() -> camps.load().stream()
                        .filter(camp -> camp.state() != Camp.State.REMOVING)
                        .filter(camp ->
                                holder(camp).filter(group -> has(group, player)).isPresent())
                        .findFirst());
    }

    /** What the camp's card says of its tie. */
    List<Text> lines(PlayerId player, Camp camp) {
        return holder(camp)
                .map(group -> {
                    Text by = Text.key("helixcore.tribe.tie_by", "Befriended by {group}.")
                            .with("group", group.name());
                    return has(group, player)
                            ? List.of(
                                    by,
                                    Text.key(
                                            "helixcore.tribe.tie_claim",
                                            "A claim of your own close to the camp stops its work."))
                            : Stream.concat(Stream.of(by), stance(player, group).stream())
                                    .toList();
                })
                .orElseGet(List::of);
    }

    // What the camp's friend is to the reader's group, when that is worth saying.
    private Optional<Text> stance(PlayerId player, Group friend) {
        return groups.of(player)
                .flatMap(mine -> groups.standing(friend.id(), mine.id()))
                .flatMap(standing -> switch (standing.kind()) {
                    case WAR -> Optional.of(Text.key("helixcore.tribe.stance_war", "At war with your group."));
                    case WAR_SOON -> Optional.of(timeToFight(standing.secondsToFight()));
                    case ALLY -> Optional.of(Text.key("helixcore.tribe.stance_ally", "Allied with your group."));
                    case NEUTRAL -> Optional.empty();
                });
    }

    // Rounded up to whole minutes once, so the hours and minutes agree.
    static Text timeToFight(long seconds) {
        long minutes = (seconds + 59) / 60;
        return Text.key(
                        "helixcore.tribe.stance_war_soon",
                        "War with your group: fighting starts in {hours} h {minutes} min.")
                .with("hours", minutes / 60, "minutes", minutes % 60);
    }

    /** The nearest camps around this one, for the members of the group it befriended only. */
    List<TribesApi.Neighbour> neighbours(PlayerId player, Camp camp) {
        Optional<Group> friend = holder(camp).filter(group -> has(group, player));
        if (friend.isEmpty() || groups.standing(friend.get().id(), "").isEmpty()) {
            return List.of();
        }
        return camps.load().stream()
                .filter(other -> !other.id().equals(camp.id()))
                .filter(other -> other.state() == Camp.State.RUNNING || other.state() == Camp.State.STOPPED)
                .filter(other -> other.centre().world().equals(camp.centre().world()))
                .filter(other -> distance(camp, other) <= NEAR)
                .sorted(Comparator.<Camp>comparingDouble(other -> distance(camp, other))
                        .thenComparing(Camp::id))
                // A camp whose standing with us cannot be read is left out, not called neutral.
                .map(other -> holder(other)
                        .map(theirs ->
                                groups.standing(friend.get().id(), theirs.id()).map(Standing::kind))
                        .orElse(Optional.of(Standing.Kind.NEUTRAL))
                        .map(kind -> new TribesApi.Neighbour(other, kind)))
                .flatMap(Optional::stream)
                .limit(SHOWN)
                .toList();
    }

    private static double distance(Camp one, Camp other) {
        return Math.hypot(
                other.centre().x() - one.centre().x(),
                other.centre().z() - one.centre().z());
    }

    boolean mayBefriend(PlayerId player, Camp camp) {
        String group = groups.selectedId(player);
        return !group.isEmpty() && holder(camp).isEmpty() && groups.may(player, group, Group.Permission.CREATURES);
    }

    boolean mayPart(PlayerId player, Camp camp) {
        return holder(camp)
                .filter(group -> has(group, player) && groups.may(player, group.id(), Group.Permission.CREATURES))
                .isPresent();
    }

    private Optional<Group> holder(Camp camp) {
        return camp.tie() == null || groups.gone(camp.tie().group())
                ? Optional.empty()
                : groups.find(camp.tie().group());
    }

    private static boolean has(Group group, PlayerId player) {
        return group.ranks().containsKey(player.value());
    }

    private Optional<Camp> find(UUID id) {
        return camps.load().stream().filter(camp -> camp.id().equals(id)).findFirst();
    }

    /** Takes the ties of ended groups out of the camp files, whether or not their land is loaded. */
    public void sweep() {
        for (Camp found : camps.load()) {
            if (found.tie() != null && groups.gone(found.tie().group())) {
                String ended = found.tie().group();
                change.apply(found.id(), camp -> {
                    if (of(camp, ended)) {
                        camps.save(camp.tied(null));
                    }
                    return null;
                });
            }
        }
    }

    private Optional<Text> refusal(PlayerId player, String group, Camp camp) {
        if (!groups.may(player, group, Group.Permission.CREATURES)) {
            return Optional.of(noRight());
        }
        if ((camp.state() != Camp.State.RUNNING && camp.state() != Camp.State.STOPPED)
                || camp.members().isEmpty()) {
            return Optional.of(gone());
        }
        if (camp.tie() != null && !groups.gone(camp.tie().group())) {
            return Optional.of(Text.key("helixcore.tribe.tie_taken", "A group has befriended that camp already."));
        }
        // A tie of an ended group counts as none, also before the sweep has cleared it.
        // Nor does the tie of a camp being removed, which may wait long to pay what it owes.
        List<Camp.Tie> current = camps.load().stream()
                .filter(other -> other.state() != Camp.State.REMOVING)
                .map(Camp::tie)
                .filter(tie -> tie != null && !groups.gone(tie.group()))
                .toList();
        if (current.stream().filter(tie -> tie.group().equals(group)).count() >= perGroup.getAsInt()) {
            return Optional.of(
                    Text.key("helixcore.tribe.tie_group_has", "Your group has as many befriended camps as it may."));
        }
        if (current.stream().anyMatch(tie -> tie.by().equals(player.value()))) {
            return Optional.of(Text.key("helixcore.tribe.tie_paid", "You have befriended a camp already."));
        }
        if (!room.test(group, camp.members().size())) {
            return Optional.of(Text.key("helixcore.tribe.tie_full", "Your group has no room for that many creatures."));
        }
        if (!rules.mayTie(camp, group, player)) {
            return Optional.of(Text.key("helixcore.tribe.tie_refused", "Another mod does not allow that."));
        }
        return Optional.empty();
    }

    private Optional<Camp> here(Optional<Home.Spot> at) {
        return at.flatMap(spot -> camps.load().stream()
                .filter(camp -> camp.state() == Camp.State.RUNNING || camp.state() == Camp.State.STOPPED)
                .filter(camp -> CampCommands.stands(camp, spot.world(), spot.x(), spot.z()))
                .findFirst());
    }

    private static boolean of(Camp camp, String group) {
        return camp.tie() != null && camp.tie().group().equals(group);
    }

    private static Text noRight() {
        return Text.key("helixcore.tribe.tie_no_right", "Your rank in your group may not do this.");
    }

    private static Text notYours() {
        return Text.key("helixcore.tribe.tie_not_yours", "Your group has not befriended that camp.");
    }

    private static Text noCamp() {
        return Text.key("helixcore.tribe.tie_no_camp", "You are not standing in a camp.");
    }

    private static Text gone() {
        return Text.key("helixcore.tribe.gone", "That camp is not there to change.");
    }

    private static Text unsaved() {
        return Text.key("helixcore.tribe.unsaved", "That could not be saved; try again.");
    }
}
