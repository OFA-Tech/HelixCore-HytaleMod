package net.ofatech.helixcore.domain.ports;

import net.ofatech.helixcore.domain.model.group.SavedGroups;

/** Keeps the groups between server runs. Groups belong to no single player, so they are kept on their own. */
public interface GroupStore {

    /**
     * @return what was saved; empty if nothing was or it could not be read
     */
    SavedGroups load();

    /**
     * @param groups every group and relationship there is now
     */
    void save(SavedGroups groups);

    /**
     * @return whether changes are being kept; false when the save is protected or the last write failed
     */
    boolean kept();
}
