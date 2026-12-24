package net.ofatech.helixcore.application.group;

import java.util.List;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.ports.GroupStore;

/** Keeps the groups in memory, so a second service made with it is a server restart. */
public final class MemoryGroupStore implements GroupStore {

    public SavedGroups saved = SavedGroups.EMPTY;
    public boolean kept = true;

    void holds(Group... groups) {
        saved = new SavedGroups(List.of(groups), List.of());
    }

    @Override
    public SavedGroups load() {
        return saved;
    }

    @Override
    public void save(SavedGroups groups) {
        saved = groups;
    }

    @Override
    public boolean kept() {
        return kept;
    }
}
