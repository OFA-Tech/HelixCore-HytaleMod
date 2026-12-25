package net.ofatech.helixcore.domain.ports;

import net.ofatech.helixcore.domain.model.contract.SavedContracts;

/** Keeps the contracts between server runs. */
public interface ContractStore {

    /**
     * @return what was saved; empty if nothing was or it could not be read
     */
    SavedContracts load();

    /**
     * @param contracts everything there is now
     * @return whether it is on disk
     */
    boolean save(SavedContracts contracts);

    /**
     * @return whether changes are being kept; false when the save is protected or the last write failed
     */
    boolean kept();

    /**
     * @return how many saved entries could not be read; they stay in the file and nothing uses them
     */
    int damaged();

    /**
     * @return whether what was saved could not be read at all, so contracts may be missing
     */
    default boolean unread() {
        return false;
    }
}
