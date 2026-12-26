package net.ofatech.helixcore.api;

import java.util.Collection;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.power.Resource;

/**
 * Energies abilities cost. The game's Mana ({@code mana}) needs no registration; other energies are registered
 * here and a player has one only while a source gives it. Get it with {@link HelixCoreApi#energies()}.
 */
public interface EnergiesApi {

    /**
     * Registers an energy; registering the same id again replaces it and keeps players' amounts.
     *
     * @param resource the energy
     */
    default void register(Resource resource) {
        register(HelixCoreApi.UNNAMED_MOD, 0, resource);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param resource what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Resource resource);

    /**
     * @param player the player
     * @param resourceId the energy's id
     * @return how much the player has now; zero if they do not have this energy
     */
    double available(PlayerId player, String resourceId);

    /**
     * Gives a player energy, for example blood for feeding; negative amounts take it. Kept between zero and the
     * energy's maximum. Does nothing for an unregistered energy or one the player does not have.
     *
     * @param player the player
     * @param resourceId the energy's id
     * @param amount how much to add
     */
    void add(PlayerId player, String resourceId, double amount);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * energies a player does not have are in it.
     *
     * @return every registered energy
     */
    Collection<Resource> registered();
}
