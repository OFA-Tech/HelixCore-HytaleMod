package net.ofatech.helixcore.domain.ports;

import java.util.Collection;
import net.ofatech.helixcore.domain.model.group.Group;

/** Keeps the groups between server runs. Groups belong to no single player, so they are kept on their own. */
public interface GroupStore {

    /**
     * @return every saved group; empty if nothing was saved or it could not be read
     */
    Collection<Group> load();

    /**
     * @param groups every group there is now
     */
    void save(Collection<Group> groups);
}
