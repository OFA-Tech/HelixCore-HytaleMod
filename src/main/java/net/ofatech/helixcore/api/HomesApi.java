package net.ofatech.helixcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import net.ofatech.helixcore.domain.model.world.Resident;

/**
 * Homes: a closed room becomes a player's home when they place the home block in it. No area is claimed; the
 * room is whatever its walls enclose. Using the block says what the room still lacks. A holder of the trait
 * {@code helixcore:needs-invitation} cannot stay inside another player's home unless invited, and a registered
 * {@link Resident} moves into a home that has none. HelixCore fires the signals {@code home:made},
 * {@code home:enter}, {@code home:leave}, {@code home:refused} and {@code resident:<id>}.
 */
public interface HomesApi {

    /**
     * Says which block marks a home and what a room needs to be one. Until a marker is set, nobody can make a
     * home.
     *
     * @param rules the rules
     */
    void rules(HomeRules rules);

    /**
     * Registers a townsperson who moves into a home that has no one.
     *
     * @param resident the townsperson
     */
    void register(Resident resident);

    /**
     * Invites a player into every home of the owner, or takes the invitation back.
     *
     * @return whether the owner has a home
     */
    boolean invite(PlayerId owner, PlayerId guest, boolean invited);

    /**
     * @return the player's homes
     */
    List<Home> of(PlayerId player);

    /**
     * @return what the home a player stands in is to them
     */
    Home.Standing standing(PlayerId player);
}
