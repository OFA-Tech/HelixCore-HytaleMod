package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.individual.Individual;

/** One saved file per creature. */
public interface IndividualStore {

    /**
     * @return every record that can be read
     */
    List<Individual> load();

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

    boolean save(Individual individual);

    boolean delete(UUID id);
}
