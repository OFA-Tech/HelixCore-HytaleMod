package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.power.Unique;

/** Powers only one player on the server can hold at a time. See {@link Unique}. */
public interface UniquesApi {

    /**
     * Registers a one-holder power; one with the same id replaces the first and keeps its holder.
     *
     * @param unique the power
     */
    default void register(Unique unique) {
        register(HelixCoreApi.UNNAMED_MOD, 0, unique);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param unique what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Unique unique);

    /**
     * Makes a player the holder.
     *
     * @return the power, or {@code Uniques.Unknown}, or {@code Uniques.Held} if someone else holds it
     */
    Result<Unique> claim(PlayerId player, String uniqueId);

    /**
     * Lets a power go, so that anyone can claim it.
     *
     * @return whether it had a holder
     */
    boolean release(String uniqueId);

    /**
     * @return who holds the power now
     */
    Optional<PlayerId> holder(String uniqueId);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * whether anyone can claim one is not said here.
     *
     * @return every registered one-holder power
     */
    List<Unique> registered();
}
