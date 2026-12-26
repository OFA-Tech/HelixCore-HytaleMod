package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.tribe.Camp;

public interface CampStore {

    List<Camp> load();

    /** False while the camps cannot be listed: {@link #load} is then empty without meaning there are none. */
    default boolean readable() {
        return true;
    }

    boolean save(Camp camp);

    /** Holds a camp's progress for {@link #load}; its file is written at its next save. */
    default void keep(Camp camp) {
        save(camp);
    }

    boolean delete(UUID id);

    /** The last members of a camp died; it is now being removed with them still listed. */
    default void died(Camp camp, List<UUID> members) {}
}
