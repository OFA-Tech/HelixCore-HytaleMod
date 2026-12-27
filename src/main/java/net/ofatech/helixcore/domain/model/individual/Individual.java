package net.ofatech.helixcore.domain.model.individual;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;

/**
 * The saved record of one creature. The record is the creature; a body is only its picture and can be made again.
 *
 * @param owner null for an adopted creature that belongs to nobody or to a group
 * @param summonId the kind of a summon; null for an adopted creature, which has a role instead
 * @param name null when it has none, such as after an admin reset it
 * @param role the NPC role of an adopted creature; null for a summon
 * @param world the world its body was last in; null when not known yet
 * @param diedAt when an adopted creature died; null while it lives. Nothing is decided about whether it returns
 * @param body the id of the last body made for it, null if it could not be spawned; it does not say whether one is
 *     out now
 * @param group the id of the group that owns an adopted creature; null when a player or nobody does
 * @param heir who gets the creature of a group that ends: its last known leader; null without a group
 * @param ties what this creature is to others; the other direction is found from them, never saved twice
 * @param fields what mods keep on it, under their own prefix
 * @param revivals how often it came back from death; one that did drops nothing when it dies again
 * @param camp the tribe camp this creature lives in, which then owns it; null otherwise
 * @param gear whole items kept by the record
 */
public record Individual(
        UUID id,
        UUID owner,
        String summonId,
        String name,
        UUID body,
        Lived lived,
        String role,
        String world,
        Instant diedAt,
        String group,
        UUID heir,
        List<Tie> ties,
        Map<String, String> fields,
        int revivals,
        UUID camp,
        String kind,
        List<Stored> gear) {

    /**
     * One relationship, such as {@code parent} or a mod's {@code mymod:rider}.
     *
     * @param record the other creature; null when the other is a player
     * @param player the other player; null when the other is a creature
     */
    public record Tie(String kind, UUID record, UUID player) {

        public Tie {
            Guard.notBlank(kind, "kind");
            if ((record == null) == (player == null)) {
                throw new DomainException("A tie is to a creature or to a player");
            }
        }
    }

    /**
     * The level and memory the record keeps for its creature. Null until a body first had them; from then on the
     * record is the truth and a body is given them.
     *
     * @param level 0 for none
     * @param areaLevel whether the level was rolled from an area's range
     */
    public record Lived(int level, CreatureMemory memory, boolean areaLevel) {

        public Lived(int level, CreatureMemory memory) {
            this(level, memory, false);
        }

        public Lived {
            Guard.notNull(memory, "memory");
        }

        public Lived remembering(CreatureMemory next) {
            return new Lived(level, next, areaLevel);
        }
    }

    public Individual(UUID id, UUID owner, String summonId, String name, UUID body) {
        this(id, owner, summonId, name, body, null);
    }

    public Individual(UUID id, UUID owner, String summonId, String name, UUID body, Lived lived) {
        this(id, owner, summonId, name, body, lived, null, null, null, null, null, null, null, 0, null, null);
    }

    public Individual(
            UUID id,
            UUID owner,
            String summonId,
            String name,
            UUID body,
            Lived lived,
            String role,
            String world,
            Instant diedAt,
            String group,
            UUID heir,
            List<Tie> ties,
            Map<String, String> fields,
            int revivals,
            UUID camp,
            String kind) {
        this(
                id, owner, summonId, name, body, lived, role, world, diedAt, group, heir, ties, fields, revivals, camp,
                kind, List.of());
    }

    public static Individual adopted(UUID id, UUID owner, String role, Lived lived, UUID body, String world) {
        return new Individual(
                id, owner, null, null, body, lived, role, world, null, null, null, null, null, 0, null, null);
    }

    /** A member of a tribe camp, with no body yet. */
    public static Individual settled(UUID id, UUID camp, String role, String world) {
        Guard.notNull(camp, "camp");
        return new Individual(
                id, null, null, null, null, null, role, world, null, null, null, null, null, 0, camp, null);
    }

    public static final int LONGEST_NAME = 32;

    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{M}\\p{N} '.\\-]+");

    // Drawn as nothing although Unicode counts them as letters or marks: fillers, joiners and variation selectors.
    private static final Pattern UNSEEN = Pattern.compile(
            "[\\x{034F}\\x{115F}\\x{1160}\\x{17B4}\\x{17B5}\\x{180B}-\\x{180F}\\x{3164}\\x{FE00}-\\x{FE0F}"
                    + "\\x{FFA0}\\x{E0100}-\\x{E01EF}]");

    public Individual {
        Guard.notNull(id, "id");
        ties = ties == null ? List.of() : List.copyOf(ties);
        fields = fields == null ? Map.of() : Map.copyOf(fields);
        gear = gear == null ? List.of() : List.copyOf(gear);
        if (gear.size() > 3) {
            throw new IllegalArgumentException("A creature can keep at most three gear items");
        }
        if (group == null) {
            heir = null;
        } else {
            Guard.notBlank(group, "group");
            Guard.notNull(heir, "heir");
        }
        if ((group != null || camp != null) && (owner != null || role == null || (group != null && camp != null))) {
            throw new DomainException(
                    "Only a creature with a role belongs to a group or a camp, and then to that alone");
        }
        if (role == null) {
            Guard.notNull(owner, "owner");
            Guard.notBlank(summonId, "summonId");
        } else {
            Guard.notBlank(role, "role");
            if (summonId != null) {
                throw new DomainException("A creature is a summon or an adopted one, not both");
            }
        }
    }

    /**
     * The one check of a name, for screen, command and API.
     *
     * @return the name without outer spaces; empty when it is not allowed
     */
    public static Optional<String> clean(String name) {
        return Optional.ofNullable(name)
                .map(String::strip)
                .filter(found -> !found.isEmpty()
                        && found.length() <= LONGEST_NAME
                        && NAME.matcher(found).matches()
                        && !UNSEEN.matcher(found).find()
                        && found.codePoints().anyMatch(Character::isLetterOrDigit));
    }

    /** As a creature of a kind another mod registers. */
    public Individual of(String nextKind) {
        return new Individual(
                id, owner, summonId, name, body, lived, role, world, diedAt, group, heir, ties, fields, revivals, camp,
                nextKind, gear);
    }

    public Individual named(String next) {
        return new Individual(
                id, owner, summonId, next, body, lived, role, world, diedAt, group, heir, ties, fields, revivals, camp,
                kind, gear);
    }

    public Individual calling(UUID next) {
        return new Individual(
                id, owner, summonId, name, next, lived, role, world, diedAt, group, heir, ties, fields, revivals, camp,
                kind, gear);
    }

    public Individual living(Lived next) {
        return new Individual(
                id, owner, summonId, name, body, next, role, world, diedAt, group, heir, ties, fields, revivals, camp,
                kind, gear);
    }

    /** The field that says which townsperson a record is; its value is the resident's id. */
    public static final String TOWNSPERSON = "helixcore:resident";

    public boolean isTownsperson() {
        return fields.containsKey(TOWNSPERSON);
    }

    public boolean isAdopted() {
        return role != null;
    }

    /** The field with the body a townsperson had when their home was broken. */
    public static final String LEFT = "helixcore:left";

    public UUID left() {
        String body = fields.get(LEFT);
        return body == null ? null : UUID.fromString(body);
    }

    /** The same one, with no body until they have a home again. */
    public Individual unhoused() {
        Map<String, String> next = new HashMap<>(fields);
        next.put(LEFT, body.toString());
        return new Individual(
                id, owner, summonId, name, null, lived, role, null, diedAt, group, heir, ties, next, revivals, camp,
                kind, gear);
    }

    /** The same one, alive, in a new body where they live now. */
    public Individual housed(UUID nextBody, String nextRole, String nextWorld) {
        return new Individual(
                id, owner, summonId, name, nextBody, lived, nextRole, nextWorld, null, group, heir, ties, fields,
                revivals, camp, kind, gear);
    }

    /** The same record with its body here; both null when it has none. */
    public Individual at(UUID nextBody, String nextWorld) {
        return new Individual(
                id, owner, summonId, name, nextBody, lived, role, nextWorld, diedAt, group, heir, ties, fields,
                revivals, camp, kind, gear);
    }

    public Individual as(String nextRole) {
        return new Individual(
                id, owner, summonId, name, body, lived, nextRole, world, diedAt, group, heir, ties, fields, revivals,
                camp, kind, gear);
    }

    public Individual died(Instant at) {
        return new Individual(
                id, owner, summonId, name, body, lived, role, world, at, group, heir, ties, fields, revivals, camp,
                kind, gear);
    }

    /** The same record alive again, with a new body that is not out yet. */
    public Individual revived(UUID nextBody) {
        return new Individual(
                id,
                owner,
                summonId,
                name,
                nextBody,
                lived,
                role,
                null,
                null,
                group,
                heir,
                ties,
                fields,
                revivals + 1,
                camp,
                kind,
                gear);
    }

    /** Neither a player, a group nor a camp owns it. */
    public boolean unowned() {
        return owner == null && group == null && camp == null;
    }

    /** The same record owned by this player and by no group; by nobody with null. */
    public Individual ownedBy(UUID next) {
        return new Individual(
                id, next, summonId, name, body, lived, role, world, diedAt, null, null, ties, fields, revivals, camp,
                kind, gear);
    }

    /** The same record owned by a group, and by no player. */
    public Individual heldBy(String nextGroup, UUID nextHeir) {
        return new Individual(
                id, null, summonId, name, body, lived, role, world, diedAt, nextGroup, nextHeir, ties, fields, revivals,
                camp, kind, gear);
    }

    public Individual tied(List<Tie> next) {
        return new Individual(
                id, owner, summonId, name, body, lived, role, world, diedAt, group, heir, next, fields, revivals, camp,
                kind, gear);
    }

    public Individual noting(Map<String, String> next) {
        return new Individual(
                id, owner, summonId, name, body, lived, role, world, diedAt, group, heir, ties, next, revivals, camp,
                kind, gear);
    }

    /** The same record with this gear kept by it. */
    public Individual withGear(List<Stored> next) {
        return new Individual(
                id, owner, summonId, name, body, lived, role, world, diedAt, group, heir, ties, fields, revivals, camp,
                kind, next);
    }
}
