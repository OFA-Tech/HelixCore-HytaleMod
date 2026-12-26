package net.ofatech.helixcore.api;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.action.Blueprint;

/**
 * The shapes players save and build with their construct power.
 *
 * <p>No call asks for a confirmation: the commands ask before they replace or delete a saved construct, so a
 * mod that offers this to a player should ask too.
 */
public interface ConstructsApi {

    /**
     * Saves the shape of what stands in front of a player, in place of one with the same name, and chooses it.
     * The world is read, so the player has to be in one.
     *
     * @param size the side of the cube that is looked at, from 1 to {@link Blueprint#LARGEST}
     * @return the construct, or {@code Constructs.BadName}, {@code Constructs.BadSize}, {@code Constructs.Empty},
     *     {@code Constructs.TooLarge} or {@code Constructs.Full}
     */
    Result<Blueprint> save(PlayerId player, String name, int size);

    /**
     * @return the construct that the player's construct power now builds, or {@code Constructs.Unknown}
     */
    Result<Blueprint> choose(PlayerId player, String name);

    /**
     * @return the construct that was deleted, or {@code Constructs.Unknown}
     */
    Result<Blueprint> delete(PlayerId player, String name);

    /**
     * @return the player's saved constructs and the name of the chosen one
     */
    Blueprint.State of(PlayerId player);
}
