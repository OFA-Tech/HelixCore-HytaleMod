package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;

/** One saved file per creature. */
public interface IndividualStore {

    /**
     * @return every readable creature record that has not ended
     */
    List<Individual> load();

    /**
     * @return the groups named by a record that holds gear, ended ones too, without reading anything again; empty
     *     when that cannot be told because a record was not read
     */
    default Optional<Set<String>> groupsWithGear() {
        return Optional.empty();
    }

    /** The record with this id, whether it has ended or not; empty when it cannot be read. */
    default Optional<Individual> find(UUID id) {
        return load().stream().filter(one -> one.id().equals(id)).findFirst();
    }

    /** @return whether the record with this id has ended and its gear waits to be collected */
    default boolean ended(UUID id) {
        return false;
    }

    /**
     * @return every ended record whose gear still waits, by id; empty when that cannot be told
     */
    default Set<UUID> endedIds() {
        return Set.of();
    }

    /**
     * Puts an item into a record's gear or takes one out, once for each move number. {@link #save} never changes the
     * gear of a record that is already saved.
     *
     * @return whether the record on disk has the move
     */
    default boolean moveGear(UUID id, long move, Stored item, boolean in) {
        return false;
    }

    /** The move is closed, so its number need not be remembered. */
    default void forgetGearMove(UUID id, long move) {}

    /** {@link #delete} keeps a record with no gear yet while this says that some is on its way. */
    default void keepWhile(Predicate<UUID> gearOnItsWay) {}

    /** @return false when the last {@link #load} could not see every record, so a missing one may still exist */
    default boolean whole() {
        return true;
    }

    /** Who a record that cannot be read belongs to, as far as it can be told; either may be null. */
    record Owner(UUID player, String summonId, String role) {

        public Owner(UUID player, String summonId) {
            this(player, summonId, null);
        }
    }

    /**
     * @return the records that are there but cannot be read, by id, as found by {@link #load}
     */
    Map<UUID, Owner> broken();

    /** Whether the latest saves reached the disk. */
    default boolean kept() {
        return true;
    }

    boolean save(Individual individual);

    /** Ends the record, keeping any gear in that file as waiting items. */
    boolean delete(UUID id);
}
