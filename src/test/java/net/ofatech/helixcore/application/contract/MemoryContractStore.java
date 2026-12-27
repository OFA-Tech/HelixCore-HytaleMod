package net.ofatech.helixcore.application.contract;

import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.ports.ContractStore;

/** Keeps the contracts in memory, so a second service made with it is a server restart. */
public final class MemoryContractStore implements ContractStore {

    public String setAside = "";

    @Override
    public String setAside() {
        return setAside;
    }

    SavedContracts saved = SavedContracts.EMPTY;
    public boolean refuses;
    /** How many of the next writes fail, with the store otherwise working. */
    int failing;

    int saves;
    public int damaged;
    public boolean unread;
    /** Runs while a write is under way. */
    public Runnable whileSaving = () -> {};

    @Override
    public boolean unread() {
        return unread;
    }

    /** The groups that a damaged entry names. */
    public java.util.Set<String> damagedDeal = java.util.Set.of();

    @Override
    public boolean unread(java.util.Set<String> one, java.util.Set<String> other) {
        return unread
                || damagedDeal.stream().anyMatch(one::contains)
                        && damagedDeal.stream().anyMatch(other::contains);
    }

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
        whileSaving.run();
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
