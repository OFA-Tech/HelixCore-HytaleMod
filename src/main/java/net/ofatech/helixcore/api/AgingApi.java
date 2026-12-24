package net.ofatech.helixcore.api;

import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.need.Aging;

/**
 * Things that grow older: what a player is (a vampire of three hundred days), what is bonded to them, and the
 * items they keep. See {@link Aging}. HelixCore fires the signal {@code aged:<id>:<stage name>} when an age
 * reaches a stage.
 */
public interface AgingApi {

    /**
     * Registers an age; one with the same id replaces the first. It runs for a player while they have the
     * trait of that id above zero.
     *
     * @param aging the age
     */
    default void register(Aging aging) {
        register(HelixCoreApi.UNNAMED_MOD, 0, aging);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param aging what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Aging aging);

    /**
     * Registers an item that turns into another with time.
     *
     * @param aging the item, what it becomes and how long it takes
     */
    default void register(Aging.OfItem aging) {
        register(HelixCoreApi.UNNAMED_MOD, 0, aging);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param aging what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Aging.OfItem aging);

    /**
     * @return a player's age in days; zero for one that has not begun
     */
    long age(PlayerId player, String agingId);

    /**
     * Makes a player's age older or younger: an elder's blood, a draught of youth. An age that has not begun
     * is not changed.
     *
     * @param days how many days to add; negative to take them away
     */
    void add(PlayerId player, String agingId, long days);
}
