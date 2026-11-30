package net.ofatech.helixcore.api;

import net.ofatech.helixcore.domain.model.action.Rite;

/**
 * Rites: patterns of blocks that do something when the block at their centre is used. See {@link Rite}.
 * HelixCore fires the signal {@code rite:<id>} when one is worked.
 */
public interface RitesApi {

    /**
     * Registers a rite; one with the same id replaces the first.
     *
     * @param rite the rite
     */
    void register(Rite rite);
}
