package net.ofatech.helixcore.application.progress;

import java.util.List;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ShopApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.LostRefund;
import net.ofatech.helixcore.application.Purchase;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.progress.Offer;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.ports.Energy;

public final class ShopService implements ShopApi {

    private final Energy energy;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final BiConsumer<PlayerId, String> signal;
    private final Entries<Offer> offers;

    /**
     * @param energy where prices are paid from
     * @param actions runs what an offer gives
     * @param signal receives {@code buy:<id>}
     */
    public ShopService(
            Tables tables,
            Energy energy,
            BiConsumer<PlayerId, List<Action>> actions,
            BiConsumer<PlayerId, String> signal) {
        offers = new Entries<>(tables, "offers", "Shop offers");
        this.energy = energy;
        this.actions = actions;
        this.signal = signal;
    }

    /** @param saveable whether a player's progress is being kept; nothing is charged while it is not */
    public void saveable(java.util.function.Predicate<PlayerId> saveable) {
        this.saveable = saveable;
    }

    private volatile java.util.function.Predicate<PlayerId> saveable = player -> true;

    private volatile java.util.function.Consumer<String> log = line -> {};

    /** @param log where a paid offer that failed is written */
    public void log(java.util.function.Consumer<String> log) {
        this.log = log;
    }

    /** @param facts who a player is, for offers that need more than the price */
    public void requirements(java.util.function.Function<PlayerId, Requirement.Facts> facts) {
        requirements = facts;
    }

    private volatile java.util.function.Function<PlayerId, Requirement.Facts> requirements =
            player -> Requirement.Facts.NONE;

    /** @return why the player may not buy this now, in words; empty when they may */
    public java.util.Optional<Text> missing(PlayerId player, Offer offer) {
        if (offer.needs().isEmpty()) {
            return java.util.Optional.empty();
        }
        Requirement.Facts facts = requirements.apply(player);
        return offer.needs().stream()
                .flatMap(need -> need.unmet(facts).map(need::why).stream())
                .findFirst();
    }

    @Override
    public Subscription register(String modId, int priority, Offer offer) {
        return offers.put(modId, priority, Guard.notNull(offer, "offer").id(), offer);
    }

    @Override
    public List<Offer> offers() {
        return List.copyOf(offers.values());
    }

    @Override
    public Result<Offer> buy(PlayerId player, String offerId) {
        Offer offer = offerId == null ? null : offers.get(offerId);
        if (offer == null) {
            return Result.failure(Error.notFound(
                    "Shop.Unknown",
                    Text.key("helixcore.refusal.shop_unknown", "The shop does not sell {name}.")
                            .with("name", offerId)));
        }
        // One purchase per player at a time; no lock is held, as charging waits for the buyer's world.
        if (!buyers.add(player)) {
            return Result.failure(Error.conflict(
                    "Shop.Busy", Text.key("helixcore.refusal.shop_busy", "Your last purchase is still being made.")));
        }
        try {
            if (!saveable.test(player)) {
                return Result.failure(Error.conflict(
                        "Shop.NotSaved",
                        Text.key(
                                "helixcore.refusal.progress_not_kept",
                                "Your progress is not being kept, so nothing was taken. Tell an admin.")));
            }
            var missing = missing(player, offer);
            if (missing.isPresent()) {
                return Result.failure(Error.conflict("Shop.Requirement", missing.get()));
            }
            return sell(player, offer);
        } finally {
            buyers.remove(player);
        }
    }

    private final java.util.Set<PlayerId> buyers = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private Result<Offer> sell(PlayerId player, Offer offer) {
        // The charge decides: it checks and takes in one step.
        if (!energy.spend(player, offer.price().resource(), offer.price().amount())) {
            double has = energy.available(player, offer.price().resource());
            return Result.failure(Error.conflict(
                    "Shop.CannotAfford",
                    Text.key("helixcore.refusal.shop_cannot_afford", "{name} costs {amount}; you have {have}.")
                            .with(
                                    "name",
                                    offer.name(),
                                    "amount",
                                    (long) offer.price().amount(),
                                    "have",
                                    (long) has)));
        }
        try {
            Purchase.during(
                    () -> refund(player, offer),
                    () -> signal.accept(player, "buy:" + offer.id()),
                    () -> actions.accept(player, offer.gives()));
        } catch (RuntimeException | LinkageError e) {
            // Part of it may have arrived, so the price stays paid and an admin settles it.
            log.accept(player.value() + " paid " + offer.price().amount() + " "
                    + offer.price().resource() + " for " + offer.id() + " and it failed while being given ("
                    + e.getMessage() + ").");
            return Result.failure(Error.failure(
                    "Shop.Failed",
                    Text.key("helixcore.refusal.shop_failed", "{name} may not have arrived in full; tell an admin.")
                            .with("name", offer.name())));
        }
        return Result.success(offer);
    }

    // For an offer whose actions turned out to do nothing.
    private void refund(PlayerId player, Offer offer) {
        String resource = offer.price().resource();
        double amount = offer.price().amount();
        if (LostRefund.giveBack(energy, player, resource, amount, offer.id(), log)) {
            log.accept(player.value() + " paid " + amount + " " + resource + " for " + offer.id()
                    + ", which did not happen; it was given back.");
        }
    }
}
