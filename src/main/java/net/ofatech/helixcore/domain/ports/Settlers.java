package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;

/** The creature records of a camp's members. */
public interface Settlers {

    /** Holds room for all of them under the creature limit, or for none. */
    Optional<List<UUID>> reserve(int count);

    /** Makes the records; false if they could not be saved. An id that already has its record counts as made. */
    boolean settle(List<UUID> ids, Camp camp);

    void release(List<UUID> ids);

    /** The camp's members whose creature died and whose record is still there. */
    List<UUID> dead(UUID camp);

    /**
     * Gives a member its one body. Call on the home's world thread, only while the land is loaded, again every few
     * seconds.
     *
     * @return whether it has a body in the world now
     */
    boolean embody(UUID id, BlockSpot home);

    /** As {@link #embody(UUID, BlockSpot)}, with a body of this game role; a body of another role is made again. */
    default boolean embody(UUID id, BlockSpot home, String role) {
        return embody(id, home);
    }

    /** The body of a creature of this role nearby that nobody owns, named or tied; empty if there is none. */
    default Optional<UUID> wanderer(BlockSpot centre, String role, int radius) {
        return Optional.empty();
    }

    /** As {@link #settle}, for a member that already has this body. */
    default boolean settle(UUID id, Camp camp, UUID body) {
        return settle(List.of(id), camp);
    }

    /** A camp member: its camp and its record. */
    record Of(UUID camp, UUID member) {}

    /** Which camp member this body is; empty for any other. */
    Optional<Of> member(UUID body);

    /** Whether a player or a group answers for the creature with this body. */
    boolean answeredFor(UUID body);

    /** Whether one of these members is alive within reach of the player; true while that cannot be told. */
    default boolean near(List<UUID> members, PlayerId player, double reach) {
        return true;
    }

    /** Points a member's loaded body at what it should fight. */
    void aim(UUID member, UUID target);

    /** Takes a member's body off this target; one that is fighting something else is left alone. */
    default void calm(UUID member, UUID target) {}

    /**
     * Deletes the records and memories and removes the bodies without death or drops, one in unloaded land when it
     * loads. False if it could not be saved. An id with no record counts as deleted: after a crash the same ids are
     * asked for again.
     */
    boolean delete(List<UUID> ids);
}
