package net.ofatech.helixcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.need.Affliction;

/** Things that get worse with time until they are cured: a venom, a curse, an infection. */
public interface AfflictionsApi {

    /**
     * Registers an affliction; one with the same id replaces it.
     *
     * @param affliction the affliction
     */
    default void register(Affliction affliction) {
        register(HelixCoreApi.UNNAMED_MOD, 0, affliction);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param affliction what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Affliction affliction);

    /**
     * Gives a player an affliction, from its beginning. One they already have goes on as it was.
     *
     * @param player the player
     * @param afflictionId the affliction
     * @return whether they caught it now
     */
    boolean afflict(PlayerId player, String afflictionId);

    /**
     * Ends an affliction of a player, at whatever stage it is.
     *
     * @param player the player
     * @param afflictionId the affliction
     * @return whether they had it
     */
    boolean cure(PlayerId player, String afflictionId);

    /**
     * @param player the player
     * @param afflictionId the affliction
     * @return the stage of it the player is in; empty if they do not have it
     */
    Optional<Affliction.Stage> stage(PlayerId player, String afflictionId);
}
