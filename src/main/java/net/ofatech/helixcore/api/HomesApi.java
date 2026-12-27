package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import net.ofatech.helixcore.domain.model.world.Resident;

/**
 * Homes: a closed room becomes a player's home when they place a bed in it, and every closed room joined to it
 * by a door is part of the same house. No area is claimed; the house is whatever its walls enclose. A holder of
 * the trait {@code helixcore:needs-invitation} cannot stay inside another player's house unless invited, and a
 * registered {@link Resident} moves into a house that has a bed to spare. HelixCore fires the signals {@code home:made},
 * {@code home:enter}, {@code home:leave}, {@code home:refused} and {@code resident:<id>}.
 */
public interface HomesApi {

    /**
     * Says which blocks are beds and doors and what a house needs. Any bed and any door, by default.
     *
     * @param rules the rules
     */
    void rules(HomeRules rules);

    /**
     * Registers a townsperson who moves into a home that has no one.
     *
     * @param resident the townsperson
     */
    default void register(Resident resident) {
        register(HelixCoreApi.UNNAMED_MOD, 0, resident);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param resident what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Resident resident);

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
     * @param residentId the id a townsperson was registered with
     * @return their saved creature, once one was made
     */
    Optional<Individual> townsperson(String residentId);

    /**
     * @return what the home a player stands in is to them
     */
    Home.Standing standing(PlayerId player);
}
