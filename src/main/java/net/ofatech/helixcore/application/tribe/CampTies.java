package net.ofatech.helixcore.application.tribe;

import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.tribe.Bush;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.PlayerItems;

/** The ties between groups and the camps they befriend. */
public final class CampTies {

    /** How many berries a tie costs; they go into the camp's store. */
    static final int PRICE = 20;

    private final BiFunction<UUID, Function<Camp, Text>, Optional<Text>> change;
    private final CampStore camps;
    private final GroupService groups;
    private final PlayerItems items;
    // Whether a group may take this many more creatures.
    private final BiPredicate<String, Integer> room;
    private final IntSupplier perGroup;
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
            InstantSource time,
            BiConsumer<String, Throwable> errors) {
        this.change = change;
        this.camps = camps;
        this.groups = groups;
        this.items = items;
        this.room = room;
        this.perGroup = perGroup;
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
            return Text.key("helixcore.tribe.tie_no_camp", "You are not standing in a camp.");
        }
        Optional<Text> refused = refusal(player, group, here.get());
        if (refused.isPresent()) {
            return refused.get();
        }
        // Outside the camps' lock: taking waits for the player's world, whose thread runs the camps.
        List<ItemCost> price = List.of(new ItemCost(Bush.BERRY.food(), PRICE));
        if (!items.take(player, Bush.BERRY.food(), PRICE)) {
            return Text.key("helixcore.tribe.tie_berries", "You need {count} berries.")
                    .with("count", PRICE);
        }
        boolean[] tied = {false};
        Text said;
        try {
            said = change.apply(here.get().id(), camp -> {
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

    private static Text gone() {
        return Text.key("helixcore.tribe.gone", "That camp is not there to change.");
    }

    private static Text unsaved() {
        return Text.key("helixcore.tribe.unsaved", "That could not be saved; try again.");
    }
}
