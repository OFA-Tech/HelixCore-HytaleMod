package net.ofatech.helixcore.application.contract;

import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.ports.ContractStore;

/** Keeps the contracts in memory, so a second service made with it is a server restart. */
public final class MemoryContractStore implements ContractStore {

    SavedContracts saved = SavedContracts.EMPTY;
    public boolean refuses;
    /** How many of the next writes fail, with the store otherwise working. */
    int failing;

    int saves;
    public int damaged;

    @Override
    public int damaged() {
        return damaged;
    }

    @Override
    public SavedContracts load() {
        return saved;
    }

    @Override
    public boolean save(SavedContracts contracts) {
        if (failing > 0) {
            failing--;
            return false;
        }
        if (!refuses) {
            saves++;
            saved = contracts;
        }
        return !refuses;
    }

    @Override
    public boolean kept() {
        return !refuses;
    }
}
