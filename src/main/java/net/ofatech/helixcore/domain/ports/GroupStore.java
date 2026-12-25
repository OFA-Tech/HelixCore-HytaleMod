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

    /** @return false when the save is protected and nothing will ever be written until a restart */
    default boolean writable() {
        return true;
    }

    /** @return whether there may be wars that cannot be read, between groups that cannot be told */
    default boolean warsUnread() {
        return false;
    }

    /**
     * @return whether that group is in a faction that is damaged in the save, so it must not join another
     */
    boolean heldBack(String groupId);

    /**
     * @return whether changes are being kept; false when the save is protected or the last write failed
     */
    boolean kept();

    /**
     * @return the wars left out because a side of theirs cannot be read: their ids by each side, and by each group of
     *     a side that is a faction held back
     */
    default java.util.Map<String, java.util.Set<String>> heldWars() {
        return java.util.Map.of();
    }

    /** @return the players whose saved wait for a main group cannot be read; kept until they are released */
    default java.util.Set<java.util.UUID> unreadWaiting() {
        return java.util.Set.of();
    }

    /** @return how many saved waits cannot be read and name no player */
    default int namelessWaiting() {
        return 0;
    }

    /** @return a line for admins when the file could not be read and was replaced; empty otherwise */
    default String setAside() {
        return "";
    }

    /** @return how many saved groups cannot be read */
    default int damagedGroups() {
        return 0;
    }

    /** @return how many saved factions are damaged or wait for a damaged group */
    default int heldFactions() {
        return 0;
    }

    /** @return whether one of the damaged groups has no readable id, so it may be any group */
    default boolean nameless() {
        return false;
    }
}
