package net.ofatech.helixcore.domain.ports;

import java.util.Collection;
import java.util.List;
import net.ofatech.helixcore.domain.model.rival.Owed;
import net.ofatech.helixcore.domain.model.rival.Rival;

/** Remembers the rivals between runs of the server. */
public interface RivalStore {

    Collection<Rival> load();

    /** @return the rewards owed, as the last {@link #load} found them */
    default List<Owed> owed() {
        return List.of();
    }

    /**
     * @return whether they were saved; what depends on it must not happen otherwise
     */
    boolean save(Collection<Rival> rivals, Collection<Owed> owed);
}
