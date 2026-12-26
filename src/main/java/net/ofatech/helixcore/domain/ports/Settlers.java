package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.tribe.Camp;

/** The creature records of a camp's members. */
public interface Settlers {

    /** Holds room for all of them under the creature limit, or for none. */
    Optional<List<UUID>> reserve(int count);

    /** Makes the records; false if they could not be saved. An id that already has its record counts as made. */
    boolean settle(List<UUID> ids, Camp camp);

    void release(List<UUID> ids);

    /**
     * Deletes the records and memories and removes the bodies without death or drops, one in unloaded land when it
     * loads. False if it could not be saved. An id with no record counts as deleted: after a crash the same ids are
     * asked for again.
     */
    boolean delete(List<UUID> ids);
}
