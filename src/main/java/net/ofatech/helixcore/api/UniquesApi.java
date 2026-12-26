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
     * Makes a player a holder. A lowered limit takes the power from nobody; only new claims are refused.
     *
     * @return the power, or {@code Uniques.Unknown}, or {@code Uniques.Held} if it has all the holders it can
     */
    Result<Unique> claim(PlayerId player, String uniqueId);

    /**
     * Takes a power from everyone who holds it, so that it can be claimed again.
     *
     * @return whether it had a holder
     */
    boolean release(String uniqueId);

    /**
     * Takes a power from one player; the others keep it.
     *
     * @return whether that player held it
     */
    boolean release(PlayerId player, String uniqueId);

    /**
     * @return who holds the power now; the earliest of them if several do
     */
    Optional<PlayerId> holder(String uniqueId);

    /**
     * @return everyone who holds the power now, earliest first
     */
    List<PlayerId> holders(String uniqueId);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * whether anyone can claim one is not said here.
     *
     * @return every registered one-holder power
     */
    List<Unique> registered();
}
