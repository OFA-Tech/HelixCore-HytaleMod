package net.ofatech.helixcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.world.Home;

/**
 * Homes: a place that belongs to a player, with a list of who has been invited in. A holder of the trait
 * {@code helixcore:needs-invitation} cannot stay inside another player's home unless invited. HelixCore fires
 * the signals {@code home:enter}, {@code home:leave} and {@code home:refused}.
 */
public interface HomesApi {

    /**
     * Claims the cube around where a player stands as their home. A player has one home; claiming again moves
     * it and keeps the guests.
     *
     * @param radius how far it reaches along each axis, from 2 to 32 blocks
     * @return the home, or {@code Homes.Radius}, {@code Homes.NoPlace}, or {@code Homes.Taken} where it would
     *     reach into someone else's
     */
    Result<Home> claim(PlayerId player, int radius);

    /**
     * @return whether the player had a home to give up
     */
    boolean release(PlayerId player);

    /**
     * Invites a player into the owner's home, or takes the invitation back.
     *
     * @return whether the owner has a home
     */
    boolean invite(PlayerId owner, PlayerId guest, boolean invited);

    /**
     * @return the player's home
     */
    Optional<Home> of(PlayerId player);

    /**
     * @return what the home a player stands in is to them
     */
    Home.Standing standing(PlayerId player);
}
