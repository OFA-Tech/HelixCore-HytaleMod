package net.ofatech.helixcore.application.progress;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ShopApi;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.progress.Offer;
import net.ofatech.helixcore.domain.ports.Energy;

public final class ShopService implements ShopApi {

    private final Energy energy;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final BiConsumer<PlayerId, String> signal;
    private final Map<String, Offer> offers = new ConcurrentHashMap<>();

    /**
     * @param energy where prices are paid from
     * @param actions runs what an offer gives
     * @param signal receives {@code buy:<id>}
     */
    public ShopService(Energy energy, BiConsumer<PlayerId, List<Action>> actions, BiConsumer<PlayerId, String> signal) {
        this.energy = energy;
        this.actions = actions;
        this.signal = signal;
    }

    @Override
    public void register(Offer offer) {
        offers.put(Guard.notNull(offer, "offer").id(), offer);
    }

    @Override
    public List<Offer> offers() {
        return List.copyOf(new TreeMap<>(offers).values());
    }

    @Override
    public Result<Offer> buy(PlayerId player, String offerId) {
        Offer offer = offerId == null ? null : offers.get(offerId);
        if (offer == null) {
            return Result.failure(Error.notFound("Shop.Unknown", "The shop does not sell " + offerId + "."));
        }
        // One buyer at a time, so two fast clicks cannot both pass the check with the same money.
        synchronized (this) {
            double has = energy.available(player, offer.price().resource());
            if (has < offer.price().amount()) {
                return Result.failure(Error.conflict(
                        "Shop.CannotAfford",
                        offer.name() + " costs " + (long) offer.price().amount() + "; you have " + (long) has + "."));
            }
            energy.spend(player, offer.price().resource(), offer.price().amount());
        }
        actions.accept(player, offer.gives());
        signal.accept(player, "buy:" + offer.id());
        return Result.success(offer);
    }
}
