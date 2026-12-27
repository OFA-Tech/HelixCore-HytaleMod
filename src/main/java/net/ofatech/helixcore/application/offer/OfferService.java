package net.ofatech.helixcore.application.offer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.offer.Offer;
import net.ofatech.helixcore.domain.ports.StateStore;

/** "Choose one" offers: at most one open per player, its time running only while they are here. */
public final class OfferService {

    private final StateStore<Offer.State> store;
    private final AbilityService abilities;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final BiConsumer<PlayerId, String> signal;
    private final Predicate<PlayerId> dead;
    private final IntSupplier defaultSeconds;
    private final Random random;
    private final Entries<Offer> offers;
    // Only the players who are here; the others are read from the store when asked.
    private final Map<PlayerId, Offer.State> states = new ConcurrentHashMap<>();

    public OfferService(
            Tables tables,
            StateStore<Offer.State> store,
            AbilityService abilities,
            BiConsumer<PlayerId, List<Action>> actions,
            BiConsumer<PlayerId, String> signal,
            Predicate<PlayerId> dead,
            IntSupplier defaultSeconds,
            Random random) {
        offers = new Entries<>(tables, "offers", "Offers");
        this.store = store;
        this.abilities = abilities;
        this.actions = actions;
        this.signal = signal;
        this.dead = dead;
        this.defaultSeconds = defaultSeconds;
        this.random = random;
    }

    public Subscription register(String modId, int priority, Offer offer) {
        return offers.put(modId, priority, Guard.notNull(offer, "offer").id(), offer);
    }

    public synchronized Result<Offer.State> give(PlayerId player, String offerId) {
        Offer offer = offerId == null ? null : offers.get(offerId);
        if (offer == null) {
            return Result.failure(Error.notFound(
                    "Offer.Unknown",
                    Text.key("helixcore.refusal.offer_unknown", "There is no offer {name}.")
                            .with("name", offerId)));
        }
        Offer.State now = of(player);
        if (now.open()) {
            return Result.failure(Error.conflict(
                    "Offer.Busy",
                    Text.key("helixcore.refusal.offer_busy", "A choice is already open. Finish it first.")));
        }
        List<String> drawn = new ArrayList<>(offer.options().stream()
                .filter(option -> possible(player, option))
                .map(Offer.Option::id)
                .toList());
        if (drawn.isEmpty()) {
            return Result.failure(Error.conflict(
                    "Offer.NothingToOffer",
                    Text.key("helixcore.refusal.offer_nothing", "There is nothing left to offer.")));
        }
        Collections.shuffle(drawn, random);
        Offer.State next = new Offer.State(
                now.number() + 1,
                offer.id(),
                drawn.subList(0, Math.min(offer.count(), drawn.size())),
                offer.seconds() > 0 ? offer.seconds() : defaultSeconds.getAsInt(),
                null);
        return save(player, next) ? Result.success(next) : notSaved();
    }

    public Optional<Offer.State> current(PlayerId player) {
        return Optional.of(of(player)).filter(Offer.State::open);
    }

    /**
     * @param number the offering the button or command was made for
     * @param index which shown option, from 1
     */
    public Result<Void> pick(PlayerId player, int number, int index) {
        Offer offer;
        Offer.Option option;
        Offer.State now;
        synchronized (this) {
            now = of(player);
            if (!now.open() || now.number() != number || now.picked() != null) {
                return gone();
            }
            if (dead.test(player)) {
                return Result.failure(Error.conflict(
                        "Offer.Dead",
                        Text.key("helixcore.refusal.offer_dead", "Choose after you are back on your feet.")));
            }
            offer = offers.get(now.offerId());
            option = index < 1 || index > now.options().size()
                    ? null
                    : option(offer, now.options().get(index - 1)).orElse(null);
            if (option == null || !possible(player, option)) {
                return Result.failure(Error.conflict(
                        "Offer.OptionGone",
                        Text.key("helixcore.refusal.offer_option", "That option can no longer be chosen.")));
            }
            // Saved before anything is given: a crash finishes this pick, or loses it, and never gives a second.
            if (!save(player, option.actions().isEmpty() ? now.picking(option.id()) : now.closed())) {
                return notSaved();
            }
        }
        if (option.abilityId() != null) {
            var granted = abilities.grant(player, option.abilityId());
            if (granted.isFailure()) {
                reopen(player, now);
                return Result.failure(granted.error());
            }
        }
        if (option.actions().isEmpty()) {
            synchronized (this) {
                save(player, of(player).closed());
            }
        } else {
            actions.accept(player, option.actions());
        }
        signal.accept(player, "offer:" + offer.id());
        return Result.success();
    }

    // Nothing was given, so the offer is as it was. Kept in memory even if the save fails, or it would be stuck.
    private synchronized void reopen(PlayerId player, Offer.State before) {
        if (of(player).number() == before.number()) {
            store.save(player, before);
            states.computeIfPresent(player, (id, old) -> before);
        }
    }

    public synchronized Result<Void> refuse(PlayerId player, int number) {
        Offer.State now = of(player);
        if (!now.open() || now.number() != number || now.picked() != null) {
            return gone();
        }
        return save(player, now.closed()) ? Result.success() : notSaved();
    }

    /** Call when a player's abilities are ready. Finishes a pick that a crash cut short. */
    public void joined(PlayerId player) {
        Offer.State now;
        synchronized (this) {
            now = store.load(player);
            states.put(player, now);
        }
        if (now.picked() == null) {
            return;
        }
        Offer offer = offers.get(now.offerId());
        Offer.Option option = option(offer, now.picked()).orElse(null);
        if (option != null
                && option.abilityId() != null
                && abilities.grant(player, option.abilityId()).isSuccess()) {
            synchronized (this) {
                save(player, of(player).closed());
            }
            signal.accept(player, "offer:" + offer.id());
        } else {
            synchronized (this) {
                save(player, of(player).picking(null));
            }
        }
    }

    public synchronized void left(PlayerId player) {
        Offer.State now = states.remove(player);
        if (now != null && now.open()) {
            store.save(player, now);
        }
    }

    /** Call every second. */
    public synchronized void tick() {
        states.forEach((player, now) -> {
            if (!now.open() || now.picked() != null) {
                return;
            }
            int left = now.secondsLeft() - 1;
            Offer.State next = left > 0 ? now.withSecondsLeft(left) : now.closed();
            states.put(player, next);
            // Leaving saves too; this bounds what a crash gives back.
            if (left <= 0 || left % 10 == 0) {
                store.save(player, next);
            }
        });
    }

    private Offer.State of(PlayerId player) {
        Offer.State here = states.get(Guard.notNull(player, "player"));
        return here != null ? here : store.load(player);
    }

    private boolean save(PlayerId player, Offer.State next) {
        if (!store.trySave(player, next)) {
            return false;
        }
        states.computeIfPresent(player, (id, old) -> next);
        return true;
    }

    private boolean possible(PlayerId player, Offer.Option option) {
        String id = option.abilityId();
        return id == null || abilities.find(id).isPresent() && !abilities.isOff(id) && !abilities.owns(player, id);
    }

    private static Optional<Offer.Option> option(Offer offer, String optionId) {
        return offer == null
                ? Optional.empty()
                : offer.options().stream()
                        .filter(option -> option.id().equals(optionId))
                        .findFirst();
    }

    private static <T> Result<T> notSaved() {
        return Result.failure(Error.conflict(
                "Offer.NotSaved", Text.key("helixcore.refusal.offer_not_saved", "That could not be saved.")));
    }

    private static <T> Result<T> gone() {
        return Result.failure(Error.conflict(
                "Offer.Gone", Text.key("helixcore.refusal.offer_gone", "That choice is no longer open.")));
    }
}
