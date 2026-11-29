package net.ofatech.helixcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.progress.Offer;

/**
 * A shop: offers paid with an energy used as a currency. Get it with {@link HelixCoreApi#shop()}. Register the
 * currency as an energy that starts empty, and give players access to it:
 *
 * <pre>{@code
 * energies.register(new Resource("gold", "Gold", 1_000_000, 0).startingEmpty());
 * shop.register(new Offer("mymod:potion", "Healing Potion", new Cost("gold", 50),
 *         List.of(new Action.GiveItem("Some_Game_Item_Id", 1))));
 * }</pre>
 */
public interface ShopApi {

    /**
     * Registers an offer; registering the same id again replaces it.
     *
     * @param offer the offer
     */
    void register(Offer offer);

    /**
     * @return the offers, in id order
     */
    List<Offer> offers();

    /**
     * Buys an offer: takes the price and runs what it gives. Fires the signal {@code buy:<id>}.
     *
     * @param player the buyer
     * @param offerId the offer's id
     * @return the offer, or {@code Shop.Unknown} or {@code Shop.CannotAfford}
     */
    Result<Offer> buy(PlayerId player, String offerId);
}
