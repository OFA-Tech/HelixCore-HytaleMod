package net.ofatech.helixcore.api;

import java.util.Collection;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.offer.Offer;

/**
 * "Choose one" offers: a player is shown a few options and takes one. At most one is open per player. Get it with
 * {@link HelixCoreApi#offers()}.
 *
 * <p>What happens to an offer is heard through {@link SignalsApi}, with the offer's id: {@code offer:<id>} after a pick,
 * {@code offer-refused:<id>} after a refusal and {@code offer-timeout:<id>} when its time ran out.
 */
public interface OffersApi {

    /**
     * Registers an offer; registering the same id again replaces it.
     *
     * @param offer the offer; keep its option ids stable, they are saved
     */
    default void register(Offer offer) {
        register(HelixCoreApi.UNNAMED_MOD, 0, offer);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param offer what to register
     * @return close it to take it out again; a player's open offer can then only be refused or run out
     */
    Subscription register(String modId, int priority, Offer offer);

    /**
     * @return a read-only copy of every registered offer
     */
    Collection<Offer> registered();

    /**
     * Opens an offer for a player. Waits for no world, so any thread may call it. Someone offline is told when they
     * join, and their time does not run until then.
     *
     * @param player the player
     * @param offerId the offer's id
     * @return what was drawn, or {@code Offer.Unknown}, {@code Offer.Busy}, {@code Offer.NothingToOffer} or
     *     {@code Offer.NotSaved}
     */
    Result<Offer.State> give(PlayerId player, String offerId);

    /**
     * @param player the player
     * @return their open offer
     */
    Optional<Offer.State> current(PlayerId player);

    /**
     * Takes an option for a player. It can wait for the player's world, so do not call it on another world's thread.
     *
     * @param player the player
     * @param number {@link Offer.State#number()} of the offer meant, so that an old button never fits a new one
     * @param index which shown option, from 1
     * @return success, or {@code Offer.Gone}, {@code Offer.Dead}, {@code Offer.OptionGone}, {@code Offer.NotSaved} or
     *     why the ability was not granted
     */
    Result<Void> pick(PlayerId player, int number, int index);

    /**
     * Closes an offer and gives nothing.
     *
     * @param player the player
     * @param number {@link Offer.State#number()} of the offer meant
     * @return success, or {@code Offer.Gone} or {@code Offer.NotSaved}
     */
    Result<Void> refuse(PlayerId player, int number);
}
