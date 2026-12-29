package net.ofatech.helixcore.api;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.individual.CreatureKind;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.CreatureSight;

/** Creatures with a saved record of their own. Named summons and adopted creatures. */
public interface IndividualsApi {

    record Change(Kind kind, Individual individual) {
        public enum Kind {
            MADE,
            CHANGED,
            DIED,
            ENDED,
            REVIVED
        }
    }

    List<Individual> of(PlayerId owner);

    /** The creatures a group owns. */
    List<Individual> ofGroup(String groupId);

    /** Every record there is, for admins. */
    List<Individual> all();

    /**
     * The items a creature keeps as gear, by item id; an item whose mod is gone is listed by its id and never deleted.
     * Refused when the record is unknown or has ended.
     */
    Result<List<Stored>> gear(UUID id);

    /**
     * Gives the item in the player's hand to the creature's record. Waits for the player's world. False when nothing
     * moved.
     */
    CompletableFuture<Result<Boolean>> giveGear(PlayerId player, UUID creature);

    /**
     * Takes one item of the creature's gear back into the player's bag, by its item. Waits for the player's world.
     * False when nothing moved, such as with a full bag.
     */
    CompletableFuture<Result<Boolean>> takeGear(PlayerId player, UUID creature, Stored item);

    /**
     * The ended creatures whose waiting gear this player may collect, by id. Reads files: call it when the page opens
     * and after a collect, not on every refresh.
     */
    Set<UUID> collectableGear(PlayerId player);

    /**
     * Collects the waiting gear of an ended creature into the player's bag, and deletes the record once its last item
     * is collected and saved. Waits for the player's world.
     */
    CompletableFuture<Result<Integer>> collectGear(PlayerId player, UUID creature);

    Optional<Individual> find(UUID id);

    /** The record that body belongs to, if it has one. */
    Optional<Individual> findByBody(UUID body);

    /**
     * How a creature is now.
     *
     * @param sight its health and place; only for one that is here, and missing for a moment after it appears
     */
    record Whereabouts(State state, CreatureSight.Sight sight) {
        public enum State {
            DEAD,
            AWAY,
            /** It is out, in an area that is not loaded. */
            UNLOADED,
            HERE
        }
    }

    Whereabouts whereabouts(Individual individual);

    /** Who answers for a creature: a player or a group, never both. */
    record Answerer(PlayerId player, String groupId) {}

    /**
     * Whether this player may ride the creature with this entity id: a summoned one only whoever summoned it, an
     * adopted one its owner or anyone in the group that owns it. A wild one is anybody's, as in Hytale. What cannot
     * be read is refused.
     */
    boolean mayRide(PlayerId rider, UUID body);

    /**
     * Who answers for the creature with this entity id, as HelixCore's own rules for a hit see it: the player of a
     * summon, named or not, or the owner or group of a saved creature.
     *
     * <p>May be called on any thread, a world thread included: it saves nothing and waits for no world. A saved creature
     * answers also while it is not loaded. An unnamed summon answers while HelixCore counts it as out, loaded or not,
     * and not after a restart or the removal of its world.
     *
     * @return empty for a creature of nobody, and for an id HelixCore does not know
     */
    Optional<Answerer> answererOf(UUID body);

    /**
     * Whether HelixCore keeps the creature with this entity id, so that a cleanup or an overload guard must leave it:
     * a summon, a creature with a saved record (a pet, a companion, a camp member, also of nobody), a townsperson who
     * moved into a home, a rival, or a body left in the world because its record cannot be read. The body of a player
     * who is online answers yes too: no cleanup may ever remove a player. May be called on any thread; it saves nothing
     * and waits for no world.
     */
    boolean keeps(UUID body);

    /** Gives one of the owner's unnamed summons of this kind a name and a record. */
    Result<Individual> name(PlayerId owner, String summonId, String name);

    Result<Individual> rename(PlayerId owner, UUID id, String name);

    Result<Individual> call(PlayerId owner, UUID id);

    Result<Individual> sendAway(PlayerId owner, UUID id);

    /**
     * Tells one creature that is out and loaded what to do. {@code NONE} takes the order back. Sending it away or
     * calling it again does too, and no order outlasts a restart. An adopted creature cannot {@code PROTECT}.
     */
    Result<Individual> order(PlayerId owner, UUID id, net.ofatech.helixcore.domain.model.summon.Summon.Stance stance);

    /** What this creature has been told; {@code NONE} also when it is not out. */
    net.ofatech.helixcore.domain.model.summon.Summon.Stance stance(UUID id);

    /**
     * Makes a record of the loaded creature with this entity id. Waits for its world.
     *
     * @param owner who it belongs to; null for nobody
     */
    Result<Individual> adopt(UUID body, PlayerId owner);

    /**
     * As {@link #adopt(UUID, PlayerId)}, as a creature of a registered kind. Refused, with nothing saved, when no such
     * kind is registered or the body's role is not the kind's.
     */
    Result<Individual> adopt(UUID body, PlayerId owner, String kindId);

    /**
     * Adds a kind of adopted creature. Once it is closed, or its mod is gone, its creatures are kept: they cannot be
     * called, revived or given, their owners can rename, send away and release them, and all works again when the kind
     * is back. A saved creature keeps its saved role.
     */
    Subscription register(String modId, int priority, CreatureKind kind);

    /** For admins: releases an adopted creature that belongs to nobody. */
    Result<Individual> releaseUnowned(UUID id);

    /** Who an adopted creature goes to: a player, a group, or, with both null, nobody. */
    record Recipient(PlayerId player, String groupId) {

        public static Recipient player(PlayerId player) {
            return new Recipient(Guard.notNull(player, "player"), null);
        }

        public static Recipient group(String groupId) {
            return new Recipient(null, Guard.notBlank(groupId, "groupId"));
        }

        public static Recipient nobody() {
            return new Recipient(null, null);
        }
    }

    /** Moves an adopted creature without asking anyone to accept; limits still hold. */
    Result<Individual> give(UUID id, Recipient to);

    /**
     * Offers the giver's adopted creature. It moves only once the other side accepts, within 60 seconds; a giver has
     * one offer open at a time.
     */
    Result<Individual> offer(PlayerId giver, UUID id, Recipient to);

    /** Takes what the giver offers this player, or a group they may answer for. */
    Result<Individual> accept(PlayerId player, PlayerId giver);

    /**
     * One relationship as seen from a creature.
     *
     * @param tie the other side, with the kind as it reads from here: a stored {@code parent} reads {@code child} from
     *     the other creature
     * @param theirs whether the other creature's record holds it
     * @param unknown whether the other record is there but cannot be read
     */
    record Tied(Individual.Tie tie, boolean theirs, boolean unknown) {}

    /** What this creature is to others, whichever record holds it. */
    List<Tied> ties(UUID id);

    /**
     * Saves a tie on this creature's record: {@code tie} says who the other is to it. The kind is {@code parent},
     * {@code child}, {@code partner} or a mod's {@code mymod:kind}.
     */
    Result<Individual> tie(UUID id, Individual.Tie tie);

    /** Removes a tie. A built-in one may be stored on either record; a mod's only on this one. */
    Result<Individual> untie(UUID id, Individual.Tie tie);

    Optional<String> field(UUID id, String key);

    /**
     * Keeps a text on the record under a mod's prefix, {@code mymod:name}: at most 16 keys of 256 characters each for
     * one mod. Players do not see it.
     *
     * @param value null to remove it
     */
    Result<Individual> setField(UUID id, String key, String value);

    /** Deletes the record. A summon stays owned, without a name; an adopted creature stays as a wild one. */
    Result<Individual> release(PlayerId owner, UUID id);

    /** For admins: takes a name away. */
    Result<Individual> resetName(UUID id);

    /**
     * What a player needs to bring a dead creature back.
     *
     * @param delay how long after its death
     * @param cost what it takes from the one who revives it; null when free
     */
    record Terms(Duration delay, ItemCost cost) {

        public Terms {
            Guard.notNull(delay, "delay");
        }
    }

    /** A mod's say in the terms of one creature: the same, other ones, or a failure with its reason. */
    @FunctionalInterface
    interface Rule {
        Result<Terms> terms(Individual dead, Terms soFar);
    }

    Subscription reviving(Rule rule);

    /** What reviving this creature needs now, or why a mod refuses it. */
    Result<Terms> terms(UUID id);

    /**
     * Brings a dead adopted creature back at once and for nothing; limits still hold. It is away until called.
     */
    Result<Individual> revive(UUID id);

    /**
     * @return how many records are there but cannot be read
     */
    Damaged damaged();

    /**
     * @param records how many records are there but cannot be read; each counts toward the server's limit
     * @param ownerUnknown how many of them do not say whose they are, so count toward nobody's
     */
    record Damaged(int records, int ownerUnknown) {}

    /** Listeners are told on HelixCore's news thread, never under its locks. */
    Subscription listen(Consumer<Change> listener);
}
