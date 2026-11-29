package net.ofatech.helixcore.api;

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
    void register(Resource resource);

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
}
