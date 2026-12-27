package net.ofatech.helixcore.application.group;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.ports.GroupStore;

/** Keeps the groups in memory, so a second service made with it is a server restart. */
public final class MemoryGroupStore implements GroupStore {

    public volatile SavedGroups saved = SavedGroups.EMPTY;
    public volatile boolean kept = true;
    public volatile boolean writable = true;

    /** Runs while the groups are being written. */
    public Runnable saving = () -> {};

    /** The groups that are damaged in the save, by id. */
    public final Set<String> unread = new HashSet<>();

    /** The groups whose faction is damaged in the save, by id. */
    public final Set<String> heldBack = new HashSet<>();

    void holds(Group... groups) {
        saved = new SavedGroups(List.of(groups), List.of());
    }

    @Override
    public SavedGroups load() {
        return saved;
    }

    @Override
    public void save(SavedGroups groups) {
        saving.run();
        if (kept) {
            saved = groups;
        }
    }

    @Override
    public boolean writable() {
        return writable;
    }

    @Override
    public boolean unread(String groupId) {
        return unread.contains(groupId);
    }

    @Override
    public boolean heldBack(String groupId) {
        return heldBack.contains(groupId);
    }

    @Override
    public boolean kept() {
        return kept;
    }

    public final java.util.Map<String, Set<String>> heldWars = new java.util.HashMap<>();
    public int damagedGroups;
    public int heldFactions;
    public boolean nameless;
    public boolean warsUnread;

    public String setAside = "";
    public Runnable afterHeldWars = () -> {};

    @Override
    public boolean warsUnread() {
        return warsUnread;
    }

    @Override
    public String setAside() {
        return setAside;
    }

    @Override
    public java.util.Map<String, Set<String>> heldWars() {
        var now = java.util.Map.copyOf(heldWars);
        afterHeldWars.run();
        return now;
    }

    @Override
    public int damagedGroups() {
        return damagedGroups;
    }

    @Override
    public int heldFactions() {
        return heldFactions;
    }

    @Override
    public boolean nameless() {
        return nameless;
    }
}
