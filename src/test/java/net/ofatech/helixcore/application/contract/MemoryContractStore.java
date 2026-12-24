package net.ofatech.helixcore.application.contract;

import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.ports.ContractStore;

/** Keeps the contracts in memory, so a second service made with it is a server restart. */
final class MemoryContractStore implements ContractStore {

    SavedContracts saved = SavedContracts.EMPTY;
    boolean refuses;

    @Override
    public SavedContracts load() {
        return saved;
    }

    @Override
    public boolean save(SavedContracts contracts) {
        if (!refuses) {
            saved = contracts;
        }
        return !refuses;
    }

    @Override
    public boolean kept() {
        return !refuses;
    }
}
