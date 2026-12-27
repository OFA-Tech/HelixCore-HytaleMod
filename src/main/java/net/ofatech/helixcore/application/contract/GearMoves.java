package net.ofatech.helixcore.application.contract;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.creature.CreatureGearPowers;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.contract.ItemMove.Way;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.IndividualStore;
import net.ofatech.helixcore.domain.ports.ItemMover;

/**
 * Moves one item between a player's bag and a creature's record with the contracts' two-step move machinery: the move
 * is written before the bag changes, done once, and its record goes only when both sides are on disk. The move
 * counter and the one-open-move-per-player check are shared with contract moves.
 *
 * <p>Kept at most three per creature. Gear can be reached through {@link #gear}, {@link #giveHeld}, {@link #take},
 * {@link #collectable} and {@link #collect}, and through commands and hub cards. {@link ItemTransfers} ends,
 * recovers and settles these moves, as it does the contract ones.
 */
public final class GearMoves {

    private static final int MAX_GEAR = 3;

    private final ContractService contracts;
    private final ItemTransfers transfers;
    private final ItemMover mover;
    private final IndividualStore individuals;
    private final GroupService groups;
    private final Executor executor;
    private final BiConsumer<String, Throwable> errors;
    /** Whether an item may be kept as gear; an item that gives nothing to a creature body is refused. */
    private final Predicate<Stored> itemMayBeKept;
    /** Whether a creature's record is being changed by another hand-over right now; no lock is held by the caller. */
    private final Predicate<UUID> recordIsBeingChanged;
    /** Puts the creature's gear powers on its body while it is out; null in tests that do not cover it. */
    private final CreatureGearPowers gearPowers;

    public GearMoves(
            ContractService contracts,
            ItemTransfers transfers,
            ItemMover mover,
            IndividualStore individuals,
            GroupService groups,
            Executor executor,
            BiConsumer<String, Throwable> errors,
            Predicate<Stored> itemMayBeKept,
            Predicate<UUID> recordIsBeingChanged,
            CreatureGearPowers gearPowers) {
        this.contracts = contracts;
        this.transfers = transfers;
        this.mover = mover;
        this.individuals = individuals;
        this.groups = groups;
        this.executor = executor;
        this.errors = errors;
        this.itemMayBeKept = itemMayBeKept;
        this.recordIsBeingChanged = recordIsBeingChanged;
        this.gearPowers = gearPowers;
        individuals.keepWhile(
                creature -> contracts.saved().moves().stream().anyMatch(move -> creature.equals(move.creature())));
        transfers.keeps(new ItemTransfers.Creatures() {
            @Override
            public boolean record(ItemMove move) {
                return individuals.moveGear(move.creature(), move.number(), move.item(), move.way() == Way.IN);
            }

            @Override
            public void closed(ItemMove move) {
                UUID creature = move.creature();
                individuals.forgetGearMove(creature, move.number());
                // The record now holds the moved item: put the creature's gear powers on its body at once.
                if (gearPowers != null && creature != null) {
                    gearPowers.gearChanged(creature);
                }
                if (individuals.ended(creature)
                        && individuals
                                .find(creature)
                                .map(one -> one.gear().isEmpty())
                                .orElse(false)) {
                    individuals.delete(creature);
                }
            }
        });
    }

    /** Gives one item from the player's bag to the creature's record. */
    public CompletableFuture<Result<Boolean>> give(PlayerId player, UUID creature, Stored item) {
        return move(player, creature, Way.IN, item);
    }

    /** Takes one item back from the creature's record into the player's bag. */
    public CompletableFuture<Result<Boolean>> take(PlayerId player, UUID creature, Stored item) {
        return move(player, creature, Way.OUT, item);
    }

    /** Gives the item in the player's hand to the creature's record; false when nothing moved. */
    public CompletableFuture<Result<Boolean>> giveHeld(PlayerId player, UUID creature) {
        return move(player, creature, Way.IN, null);
    }

    /**
     * Collects the gear of an ended creature's record into the player's bag, and deletes the record file once its last
     * item is collected and saved.
     */
    public CompletableFuture<Result<Integer>> collect(PlayerId player, UUID creature) {
        return transfers.alone(player, Result.failure(nothingToCollect()), () -> {
            Optional<Individual> found = individuals.find(creature);
            if (found.isEmpty()) {
                return CompletableFuture.completedFuture(Result.failure(unknownCreature()));
            }
            Individual individual = found.get();
            if (!individuals.ended(creature)) {
                return CompletableFuture.completedFuture(Result.failure(notEnded()));
            }
            Result<?> may = mayCollect(player, individual);
            if (!may.isSuccess()) {
                return CompletableFuture.completedFuture(Result.failure(may.error()));
            }
            if (individual.gear().isEmpty()) {
                // Left behind if the server stopped after the last item was collected.
                individuals.delete(creature);
                return CompletableFuture.completedFuture(Result.failure(nothingToCollect()));
            }
            return collectOne(player, creature, 0, new ArrayList<>());
        });
    }

    /**
     * The ended creatures whose waiting gear this player may collect, by id. The same {@link #mayCollect} check that
     * collect uses, so the list and the button can never disagree. Reads files: call it when the page opens and after
     * a collect, not on every refresh.
     */
    public Set<UUID> collectable(PlayerId player) {
        Set<UUID> waiting = new java.util.LinkedHashSet<>();
        for (UUID id : individuals.endedIds()) {
            Optional<Individual> found = individuals.find(id);
            if (found.isEmpty() || found.get().gear().isEmpty()) {
                continue;
            }
            if (mayCollect(player, found.get()).isSuccess()) {
                waiting.add(id);
            }
        }
        return waiting;
    }

    /** Whether gear may be given on this server: {@link ContractRules#gear()}. */
    public boolean gearOn() {
        return contracts.rules().gear();
    }

    /** The items a creature keeps as gear, by item id; an item whose mod is gone is listed by its id. Refused when the
     * record is unknown or has ended: ended records are collected, not listed. */
    public Result<List<Stored>> gear(UUID creature) {
        Optional<Individual> found = individuals.find(creature);
        if (found.isEmpty()) {
            return Result.failure(unknownCreature());
        }
        if (individuals.ended(creature)) {
            return Result.failure(notListed());
        }
        return Result.success(found.get().gear());
    }

    /** As {@link #gear(UUID)}, for a player: only for one who may keep gear on the creature. */
    public Result<List<Stored>> gear(PlayerId player, UUID creature) {
        Result<List<Stored>> kept = gear(creature);
        if (!kept.isSuccess()) {
            return kept;
        }
        Result<?> may = mayKeep(player, individuals.find(creature).orElseThrow());
        return may.isSuccess() ? kept : Result.failure(may.error());
    }

    // stuck holds the items the bag did not take, such as one whose mod is gone: they stay and block nothing.
    private CompletableFuture<Result<Integer>> collectOne(
            PlayerId player, UUID creature, int given, List<Stored> stuck) {
        UUID playerId = player.value();
        Result<SavedContracts> begun = contracts.update(saved -> {
            if (saved.moveIsOpen(playerId)) {
                return Result.failure(moving());
            }
            Optional<Individual> current = individuals.find(creature);
            if (current.isEmpty()) {
                return Result.failure(unknownCreature());
            }
            Result<?> may = mayCollect(player, current.get());
            if (!may.isSuccess()) {
                return Result.failure(may.error());
            }
            List<Stored> left = new ArrayList<>(current.get().gear());
            stuck.forEach(left::remove);
            if (left.isEmpty()) {
                return Result.failure(nothingToCollect());
            }
            return beginOut(saved, playerId, creature, current.get(), left.get(0));
        });
        if (!begun.isSuccess()) {
            return CompletableFuture.completedFuture(
                    given > 0 || !stuck.isEmpty() ? Result.success(given) : Result.failure(begun.error()));
        }
        ItemMove move =
                begun.value().moveOf(playerId).orElseThrow(() -> new IllegalStateException("begun move missing"));
        // A group can end just before the open move reaches the contracts save.
        Optional<Individual> current = individuals.find(creature);
        if (current.isPresent() && current.get().group() != null) {
            Result<?> may = mayCollect(player, current.get());
            if (!may.isSuccess()) {
                finishMove(move.number());
                return CompletableFuture.completedFuture(Result.failure(may.error()));
            }
        }
        return transfers
                .end(move, mover.give(player, move.item(), move.number()))
                .thenComposeAsync(
                        end -> {
                            if (end == ItemTransfers.End.UNFINISHED) {
                                return CompletableFuture.completedFuture(Result.failure(notSavedYet()));
                            }
                            boolean moved = end == ItemTransfers.End.MOVED;
                            if (!moved) {
                                stuck.add(move.item());
                            }
                            return collectOne(player, creature, moved ? given + 1 : given, stuck);
                        },
                        executor);
    }

    // Another member's open move of an equal item counts against the copies the record holds.
    private Result<SavedContracts> beginOut(
            SavedContracts saved, UUID playerId, UUID creature, Individual current, Stored item) {
        long openOut = saved.moves().stream()
                .filter(one -> creature.equals(one.creature())
                        && one.way() == Way.OUT
                        && one.item().equals(item))
                .count();
        long copies = current.gear().stream().filter(item::equals).count();
        if (copies <= openOut) {
            return Result.failure(notHeld());
        }
        return Result.success(saved.begun(ItemMove.gear(
                saved.nextMoveNumber(contracts.now()), Way.OUT, playerId, creature, item, contracts.now())));
    }

    // A null item on the way in means whatever the player holds.
    private CompletableFuture<Result<Boolean>> move(PlayerId player, UUID creature, Way way, Stored item) {
        UUID playerId = player.value();
        return transfers.alone(player, Result.failure(moving()), () -> {
            Optional<Individual> found = individuals.find(creature);
            if (found.isEmpty()) {
                return CompletableFuture.completedFuture(Result.failure(unknownCreature()));
            }
            Individual individual = found.get();
            Result<?> may = way == Way.IN ? mayGive(player, individual) : mayKeep(player, individual);
            if (!may.isSuccess()) {
                return CompletableFuture.completedFuture(Result.failure(may.error()));
            }
            if (way == Way.IN && !contracts.rules().gear()) {
                return CompletableFuture.completedFuture(Result.failure(gearOff()));
            }
            if (way == Way.IN && item != null && !itemMayBeKept.test(item)) {
                return CompletableFuture.completedFuture(Result.failure(givesNothing()));
            }
            if (way == Way.OUT && !individual.gear().contains(item)) {
                return CompletableFuture.completedFuture(Result.failure(notHeld()));
            }
            // Look at the hand before the move is begun: an empty or wrong hand refuses without an open move.
            if (way == Way.IN) {
                return mover.inHand(player, 1)
                        .thenComposeAsync(
                                hand -> {
                                    if (!hand.isSuccess()) {
                                        return CompletableFuture.completedFuture(Result.failure(hand.error()));
                                    }
                                    ItemMover.Stack stack = hand.value();
                                    if (item != null && !stack.item().equals(item)) {
                                        return CompletableFuture.completedFuture(Result.failure(wrongItem()));
                                    }
                                    if (!itemMayBeKept.test(stack.item())) {
                                        return CompletableFuture.completedFuture(Result.failure(givesNothing()));
                                    }
                                    return beginIn(player, creature, stack);
                                },
                                executor);
            }
            return beginTake(player, creature, item);
        });
    }

    private CompletableFuture<Result<Boolean>> beginIn(PlayerId player, UUID creature, ItemMover.Stack stack) {
        UUID playerId = player.value();
        Result<SavedContracts> begun = contracts.update(saved -> {
            if (saved.moveIsOpen(playerId)) {
                return Result.failure(moving());
            }
            // Asked again: reading the hand took a while.
            Optional<Individual> current = individuals.find(creature);
            if (current.isEmpty() || individuals.ended(creature)) {
                return Result.failure(unknownCreature());
            }
            Result<?> may = mayGive(player, current.get());
            if (!may.isSuccess()) {
                return Result.failure(may.error());
            }
            long openIn = saved.moves().stream()
                    .filter(one -> creature.equals(one.creature()) && one.way() == Way.IN)
                    .count();
            if (current.get().gear().size() + openIn >= MAX_GEAR) {
                return Result.failure(atLimit());
            }
            return Result.success(saved.begun(ItemMove.gear(
                    saved.nextMoveNumber(contracts.now()), Way.IN, playerId, creature, stack.item(), contracts.now())));
        });
        // A delete, an end or a lost right that ran after the move was saved must not let the bag change.
        if (begun.isSuccess()) {
            if (recordIsBeingChanged.test(creature)) {
                finishMove(begun.value().moveOf(playerId).orElseThrow().number());
                return CompletableFuture.completedFuture(Result.failure(beingChanged()));
            }
            Optional<Individual> again = individuals.find(creature);
            if (again.isEmpty() || individuals.ended(creature)) {
                finishMove(begun.value().moveOf(playerId).orElseThrow().number());
                return CompletableFuture.completedFuture(Result.failure(unknownCreature()));
            }
            Result<?> may = mayGive(player, again.get());
            if (!may.isSuccess()) {
                finishMove(begun.value().moveOf(playerId).orElseThrow().number());
                return CompletableFuture.completedFuture(Result.failure(may.error()));
            }
        }
        return run(player, begun, move -> mover.take(player, stack, move.number()));
    }

    private CompletableFuture<Result<Boolean>> beginTake(PlayerId player, UUID creature, Stored item) {
        UUID playerId = player.value();
        Result<SavedContracts> begun = contracts.update(saved -> {
            if (saved.moveIsOpen(playerId)) {
                return Result.failure(moving());
            }
            Optional<Individual> current = individuals.find(creature);
            if (current.isEmpty()) {
                return Result.failure(unknownCreature());
            }
            return beginOut(saved, playerId, creature, current.get(), item);
        });
        // A delete or an end that ran after the move was saved must not let the bag change.
        if (begun.isSuccess()) {
            if (recordIsBeingChanged.test(creature)) {
                finishMove(begun.value().moveOf(playerId).orElseThrow().number());
                return CompletableFuture.completedFuture(Result.failure(beingChanged()));
            }
            Optional<Individual> again = individuals.find(creature);
            if (again.isEmpty() || individuals.ended(creature)) {
                finishMove(begun.value().moveOf(playerId).orElseThrow().number());
                return CompletableFuture.completedFuture(Result.failure(unknownCreature()));
            }
            Result<?> may = mayKeep(player, again.get());
            if (!may.isSuccess()) {
                finishMove(begun.value().moveOf(playerId).orElseThrow().number());
                return CompletableFuture.completedFuture(Result.failure(may.error()));
            }
        }
        // The item gives nothing from here on, before the bag is touched.
        if (begun.isSuccess() && gearPowers != null) {
            gearPowers.gearChanged(creature);
        }
        return run(player, begun, move -> mover.give(player, item, move.number()));
    }

    private CompletableFuture<Result<Boolean>> run(
            PlayerId player, Result<SavedContracts> begun, Function<ItemMove, CompletableFuture<Boolean>> doing) {
        if (!begun.isSuccess()) {
            return CompletableFuture.completedFuture(Result.failure(begun.error()));
        }
        ItemMove move =
                begun.value().moveOf(player.value()).orElseThrow(() -> new IllegalStateException("begun move missing"));
        return transfers
                .end(move, doing.apply(move))
                .thenApply(end -> end == ItemTransfers.End.UNFINISHED
                        ? Result.<Boolean>failure(notSavedYet())
                        : Result.success(end == ItemTransfers.End.MOVED));
    }

    private void finishMove(long number) {
        contracts.update(saved -> Result.success(saved.finished(number, false)));
    }

    private Result<?> mayCollect(PlayerId player, Individual individual) {
        if (individual.group() != null) {
            Optional<UUID> leader = groups.savedLastLeader(individual.group());
            if (leader.isPresent()) {
                return leader.get().equals(player.value()) ? Result.success() : Result.failure(notYourCreature());
            }
        }
        return mayKeep(player, individual);
    }

    // Giving only: a dead creature still gives its gear back.
    private Result<?> mayGive(PlayerId player, Individual individual) {
        Result<?> may = mayKeep(player, individual);
        return may.isSuccess() && individual.diedAt() != null ? Result.failure(dead()) : may;
    }

    private Result<?> mayKeep(PlayerId player, Individual individual) {
        if (individual.isTownsperson()) {
            return Result.failure(Error.forbidden(
                    "Individual.Townsperson",
                    Text.key("helixcore.refusal.creature_townsperson", "That is a townsperson.")));
        }
        UUID owner = individual.owner();
        if (owner != null) {
            return owner.equals(player.value()) ? Result.success() : Result.failure(notYourCreature());
        }
        String group = individual.group();
        if (group != null) {
            Result<Group> allowed = groups.allowed(player, group, Group.Permission.CREATURES);
            return allowed.isSuccess() ? Result.success() : Result.failure(allowed.error());
        }
        return Result.failure(noOwner());
    }

    private static Error unknownCreature() {
        return Error.notFound(
                "Gear.UnknownCreature",
                Text.key("helixcore.refusal.gear_unknown_creature", "There is no such creature."));
    }

    private static Error dead() {
        return Error.validation(
                "Gear.Dead",
                Text.key("helixcore.refusal.gear_dead", "That creature is dead. It cannot be given anything."));
    }

    private static Error notYourCreature() {
        return Error.forbidden(
                "Gear.NotYourCreature",
                Text.key("helixcore.refusal.gear_not_your_creature", "That creature is not yours."));
    }

    private static Error noOwner() {
        return Error.forbidden(
                "Gear.NoOwner",
                Text.key("helixcore.refusal.gear_no_owner", "A creature of nobody cannot be given gear."));
    }

    private static Error atLimit() {
        return Error.validation(
                "Gear.AtLimit",
                Text.key("helixcore.refusal.gear_at_limit", "A creature can keep at most three gear items."));
    }

    private static Error givesNothing() {
        return Error.validation(
                "Gear.GivesNothing",
                Text.key("helixcore.refusal.gear_gives_nothing", "That item gives a creature nothing it can use."));
    }

    private static Error wrongItem() {
        return Error.validation(
                "Gear.WrongItem", Text.key("helixcore.refusal.gear_wrong_item", "That is not the item you hold."));
    }

    private static Error notHeld() {
        return Error.notFound(
                "Gear.NotHeld", Text.key("helixcore.refusal.gear_not_held", "The creature does not have that item."));
    }

    private static Error nothingToCollect() {
        return Error.notFound(
                "Gear.NothingToCollect",
                Text.key("helixcore.refusal.gear_nothing_to_collect", "There is nothing to collect."));
    }

    private static Error moving() {
        return Error.validation(
                "Gear.Moving", Text.key("helixcore.refusal.gear_moving", "Your last items are still on their way."));
    }

    private static Error beingChanged() {
        return Error.validation(
                "Gear.BeingChanged",
                Text.key(
                        "helixcore.refusal.gear_being_changed",
                        "That creature is being handed to another owner right now."));
    }

    private static Error notSaved() {
        return Error.failure(
                "Gear.NotSaved",
                Text.key("helixcore.refusal.gear_not_saved", "The server cannot save right now, so nothing changed."));
    }

    private static Error notEnded() {
        return Error.validation(
                "Gear.NotEnded", Text.key("helixcore.refusal.gear_not_ended", "That creature's record has not ended."));
    }

    private static Error notListed() {
        return Error.validation(
                "Gear.NotListed",
                Text.key(
                        "helixcore.refusal.gear_not_listed",
                        "That creature's record has ended. Collect its gear instead of listing it."));
    }

    private static Error notSavedYet() {
        return Error.failure(
                "Gear.NotSavedYet",
                Text.key("helixcore.refusal.gear_not_saved_yet", "The server could not confirm this move yet."));
    }

    private static Error gearOff() {
        return Error.validation(
                "Gear.GearOff",
                Text.key("helixcore.refusal.gear_off", "Creature gear is switched off on this server."));
    }
}
