package net.ofatech.helixcore.api;

import java.util.Optional;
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
    void register(Unique unique);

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
}
