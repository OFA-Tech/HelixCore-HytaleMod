package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.individual.Individual;

/** One saved file per creature. */
public interface IndividualStore {

    /**
     * @return every record that can be read
     */
    List<Individual> load();

    /**
     * @return the ids of the records that are there but cannot be read, as found by {@link #load}
     */
    Set<UUID> broken();

    boolean save(Individual individual);

    boolean delete(UUID id);
}
