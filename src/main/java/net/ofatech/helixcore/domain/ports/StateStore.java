package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * Where one feature's state per player is kept between sessions.
 *
 * @param <T> the feature's state
 */
public interface StateStore<T> {

    /**
     * @param player the player
     * @return what was saved, or the feature's empty state
     */
    T load(PlayerId player);

    void save(PlayerId player, T state);

    /** As {@link #save}, for a change that must not be made if it cannot be kept. */
    default boolean trySave(PlayerId player, T state) {
        save(player, state);
        return true;
    }
}
