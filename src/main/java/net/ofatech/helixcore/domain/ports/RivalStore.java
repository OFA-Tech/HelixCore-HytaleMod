package net.ofatech.helixcore.domain.ports;

import java.util.Collection;
import net.ofatech.helixcore.domain.model.rival.Rival;

/** Remembers the rivals between runs of the server. */
public interface RivalStore {

    Collection<Rival> load();

    /**
     * @return whether they were saved; what depends on it must not happen otherwise
     */
    boolean save(Collection<Rival> rivals);
}
