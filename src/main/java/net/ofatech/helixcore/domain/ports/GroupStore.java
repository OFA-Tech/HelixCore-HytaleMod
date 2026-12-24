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
     * @param groupId a group that was not loaded
     * @return whether it may still be in the save: it is damaged there, or the groups could not be read at all
     */
    boolean unread(String groupId);

    /**
     * @return whether that group is in a faction that is damaged in the save, so it must not join another
     */
    boolean heldBack(String groupId);

    /**
     * @return whether changes are being kept; false when the save is protected or the last write failed
     */
    boolean kept();
}
