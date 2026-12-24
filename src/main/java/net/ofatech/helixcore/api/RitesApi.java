package net.ofatech.helixcore.api;

import net.ofatech.controlcore.domain.event.Subscription;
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
    default void register(Rite rite) {
        register(HelixCoreApi.UNNAMED_MOD, 0, rite);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param rite what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Rite rite);
}
