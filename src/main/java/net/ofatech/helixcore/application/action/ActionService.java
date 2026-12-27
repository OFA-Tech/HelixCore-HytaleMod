package net.ofatech.helixcore.application.action;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.api.ChoicesApi;
import net.ofatech.helixcore.api.EnergiesApi;
import net.ofatech.helixcore.api.FormsApi;
import net.ofatech.helixcore.api.LevelsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.api.SummonsApi;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Purchase;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.ports.ActionWorld;

public final class ActionService implements ActionsApi {

    private static final String BONUS = "bonus:";
    private static final String STATUS = "status:";
    private static final String COPIED = "copied";

    private final ActionWorld world;
    private final PowersApi powers;
    private final EnergiesApi energies;
    private final FormsApi forms;
    private final ProgressApi progress;
    private final LevelsApi levels;
    private final ChoicesApi choices;
    private volatile BiConsumer<PlayerId, Action.Standing> standings = (player, standing) -> {};
    private volatile BiConsumer<PlayerId, Action> afflictions = (player, action) -> {};
    private volatile BiConsumer<PlayerId, Action> constructs = (player, action) -> {};
    private volatile BiConsumer<PlayerId, Action> weapons = (player, action) -> {};
    private final SummonsApi summons;
    private final BiConsumer<String, Throwable> errors;
    private final Clock clock;
    /** When each timed trait bonus ends, by player then trait id; one bonus per trait, the newest replaces. */
    private final Map<PlayerId, Map<String, Instant>> bonuses = new HashMap<>();

    private volatile BiConsumer<PlayerId, String> training = (player, drill) -> {};
    private volatile BiConsumer<PlayerId, Action.Age> ages = (player, age) -> {};
    private volatile BiConsumer<PlayerId, String> rerolls = (player, gene) -> {};
    private volatile java.util.function.Consumer<PlayerId> upgrading = player -> {};

    /** @param handler upgrades the item a player holds */
    public void onUpgrade(java.util.function.Consumer<PlayerId> handler) {
        upgrading = handler;
    }

    private volatile java.util.function.Consumer<net.ofatech.helixcore.domain.model.action.Reaction> reactors =
            reaction -> {};

    /** @param handler takes the reactions between marks to where marks are kept */
    public void onReaction(java.util.function.Consumer<net.ofatech.helixcore.domain.model.action.Reaction> handler) {
        reactors = handler;
    }

    @Override
    public void react(net.ofatech.helixcore.domain.model.action.Reaction reaction) {
        reactors.accept(reaction);
    }

    /** @param handler rolls a gene of a player again */
    public void onReroll(BiConsumer<PlayerId, String> handler) {
        rerolls = handler;
    }

    private volatile java.util.function.BiPredicate<PlayerId, Action.TakeItem> inventory = (player, take) -> false;
    private volatile BiConsumer<PlayerId, Action> travel = (player, action) -> {};
    private volatile BiConsumer<java.time.Duration, Runnable> later = (delay, work) -> {};
    private volatile BiConsumer<PlayerId, Action.Flag> flags = (player, flag) -> {};
    private volatile BiConsumer<PlayerId, Action> uniques = (player, action) -> {};
    private volatile BiConsumer<PlayerId, Action.Custom> customs = (player, action) -> {};
    private volatile net.ofatech.helixcore.domain.ports.PlayerFacts facts;

    private final Map<String, List<List<Action>>> reactions = new java.util.concurrent.ConcurrentHashMap<>();

    public ActionService(
            ActionWorld world,
            PowersApi powers,
            EnergiesApi energies,
            FormsApi forms,
            ProgressApi progress,
            LevelsApi levels,
            ChoicesApi choices,
            SummonsApi summons,
            BiConsumer<String, Throwable> errors,
            Clock clock) {
        this.world = world;
        this.powers = powers;
        this.energies = energies;
        this.forms = forms;
        this.progress = progress;
        this.levels = levels;
        this.choices = choices;
        this.summons = summons;
        this.errors = errors;
        this.clock = clock;
    }

    /**
     * Says what moves a standing, such as karma, when an action asks for it.
     *
     * @param mover receives the player and the action
     */
    public void onStanding(BiConsumer<PlayerId, Action.Standing> mover) {
        standings = mover;
    }

    /**
     * Says what evolves, releases and seals weapons when an action asks for it.
     *
     * @param handler receives the player and an {@link Action.Evolve}, {@link Action.Release} or
     *     {@link Action.Seal}
     */
    public void onWeapon(BiConsumer<PlayerId, Action> handler) {
        weapons = handler;
    }

    /**
     * Says what builds constructs and moves things by telekinesis when an action asks for it.
     *
     * @param handler receives the player and an {@link Action.Construct}, {@link Action.Grab} or
     *     {@link Action.Hurl}
     */
    public void onConstruct(BiConsumer<PlayerId, Action> handler) {
        constructs = handler;
    }

    /**
     * @param facts what {@link Action.If} asks about a player; without it every condition is false
     */
    public void conditions(net.ofatech.helixcore.domain.ports.PlayerFacts facts) {
        this.facts = facts;
    }

    /**
     * @param handler receives the player and an {@link Action.Claim} or {@link Action.Renounce}
     */
    public void onUnique(BiConsumer<PlayerId, Action> handler) {
        uniques = handler;
    }

    /**
     * @param scheduler runs work after a wait; without one, {@link Action.Repeat} runs once and
     *     {@link Action.After} never
     */
    public void later(BiConsumer<java.time.Duration, Runnable> scheduler) {
        later = scheduler;
    }

    /**
     * @param handler receives the player and an action of an addon
     */
    public void onCustom(BiConsumer<PlayerId, Action.Custom> handler) {
        customs = handler;
    }

    /**
     * @param handler receives the player and an {@link Action.Flag}
     */
    public void onFlag(BiConsumer<PlayerId, Action.Flag> handler) {
        flags = handler;
    }

    /**
     * @param handler receives the player and an {@link Action.Discover} or {@link Action.Travel}
     */
    public void onTravel(BiConsumer<PlayerId, Action> handler) {
        travel = handler;
    }

    /**
     * @param handler takes the items of an {@link Action.TakeItem} from a player, and says whether it could
     */
    public void onTakeItem(java.util.function.BiPredicate<PlayerId, Action.TakeItem> handler) {
        inventory = handler;
    }

    /**
     * @param handler receives the player and an {@link Action.Age}
     */
    public void onAge(BiConsumer<PlayerId, Action.Age> handler) {
        ages = handler;
    }

    /**
     * @param handler opens a drill, by id, for a player
     */
    public void onTraining(BiConsumer<PlayerId, String> handler) {
        training = handler;
    }

    /**
     * Says what gives and cures afflictions when an action asks for it.
     *
     * @param handler receives the player and an {@link Action.Afflict} or {@link Action.Cure}
     */
    public void onAffliction(BiConsumer<PlayerId, Action> handler) {
        afflictions = handler;
    }

    private volatile java.util.concurrent.Executor summoning = Runnable::run;
    private final Map<PlayerId, CompletableFuture<Void>> summonTurns = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * @param executor runs what actions do with summons, as that saves files and waits for worlds; without one it
     *     runs on the calling thread
     */
    public void summoning(java.util.concurrent.Executor executor) {
        summoning = executor;
    }

    /** Told when a paid summon, dismissal, capture or move to or from an instance did not happen. */
    public interface Refused {
        /** @param why the refusal; {@code null} when there is nothing to say */
        void tell(PlayerId player, Error why, boolean givenBack);
    }

    /**
     * @param told tells the player what became of the price
     * @param dismisses sends a player's summons away, and says whether any were out
     */
    public void purchases(Refused told, java.util.function.Predicate<PlayerId> dismisses) {
        refused = told;
        this.dismisses = dismisses;
    }

    private volatile Refused refused = (player, why, givenBack) -> {};
    private volatile java.util.function.Predicate<PlayerId> dismisses;

    private static final Error NOT_STARTED = Error.failure(
            "Instance.NotStarted", Text.key("helixcore.refusal.instance_not_started", "That place did not open."));

    // What a paid run turned out to do. Summons answer on their own thread and instances on a world's.
    private final class Bought {

        private final PlayerId player;
        private final Purchase.Paid paid;
        private int left;
        private boolean happened;
        private boolean nothing;
        private Error why;

        Bought(PlayerId player, List<Action> actions, Purchase.Paid paid) {
            this.player = player;
            this.paid = paid;
            left = (int) actions.stream().filter(ActionService::answersLater).count();
            if (left > 0) {
                paid.defer();
            }
            happened = actions.size() > left;
        }

        synchronized void did() {
            happened = true;
            settle();
        }

        synchronized void didNot(Error reason) {
            nothing = true;
            why = reason == null ? why : reason;
            settle();
        }

        private void settle() {
            if (--left != 0) {
                return;
            }
            if (!nothing) {
                paid.stands();
                return;
            }
            if (happened) {
                paid.stands();
            } else {
                paid.giveBack();
            }
            refused.tell(player, why, !happened);
        }
    }

    // Whether an action says only later if it happened.
    private static boolean answersLater(Action action) {
        return action instanceof Action.Summon
                || action instanceof Action.Offer
                || action instanceof Action.Dismiss
                || action instanceof Action.Capture
                || action instanceof Action.EnterInstance
                || action instanceof Action.LeaveInstance;
    }

    /** Who hands out "choose one" offers. */
    public void offers(java.util.function.BiFunction<PlayerId, String, Result<?>> giver) {
        offering = giver;
    }

    private volatile java.util.function.BiFunction<PlayerId, String, Result<?>> offering =
            (player, offer) -> Result.success(offer);

    // Answers at once, but a refused one must give a price back like the others.
    private void offer(PlayerId player, String offerId, Bought bought) {
        Result<?> given = offering.apply(player, offerId);
        if (bought == null) {
            return;
        }
        if (given.isSuccess()) {
            bought.did();
        } else {
            bought.didNot(given.error());
        }
    }

    private void instance(PlayerId player, Action action, Bought bought) {
        world.instance(player, action, started -> {
            // Off the world's thread, where giving a price back belongs.
            if (bought != null) {
                summon(player, () -> {
                    if (started) {
                        bought.did();
                    } else {
                        bought.didNot(world.holds(player) ? null : NOT_STARTED);
                    }
                });
            }
        });
    }

    private void summon(PlayerId player, Bought bought, Supplier<Result<?>> work) {
        summon(player, () -> {
            if (!present.test(player)) {
                if (bought != null) {
                    bought.didNot(null);
                }
                return;
            }
            Result<?> result;
            try {
                result = work.get();
            } catch (RuntimeException | LinkageError e) {
                // Unknown whether it happened, so what was paid stays paid.
                if (bought != null) {
                    errors.accept("A summon of " + player.value() + " failed; what was paid for it stays paid", e);
                    bought.did();
                    return;
                }
                throw e;
            }
            if (bought == null) {
                return;
            }
            if (result == null || result.isSuccess()) {
                bought.did();
            } else {
                bought.didNot(result.error());
            }
        });
    }

    private Result<?> dismissed(PlayerId player) {
        if (dismisses == null) {
            summons.dismiss(player);
            return null;
        }
        return dismisses.test(player)
                ? null
                : Result.failure(Error.notFound(
                        "Summon.NothingOut",
                        Text.key("helixcore.refusal.summon_nothing_out", "You have no summon out.")));
    }

    // One at a time and in order for each player: a call followed by a dismissal must not end with the body out.
    private void summon(PlayerId player, Runnable work) {
        CompletableFuture<Void> done = new CompletableFuture<>();
        CompletableFuture<Void> before = summonTurns.put(player, done);
        (before == null ? CompletableFuture.<Void>completedFuture(null) : before)
                .whenComplete((nothing, failed) -> summoning.execute(() -> {
                    try {
                        work.run();
                    } catch (RuntimeException e) {
                        errors.accept("Could not handle a summon of " + player.value(), e);
                    } finally {
                        summonTurns.remove(player, done);
                        done.complete(null);
                    }
                }));
    }

    @Override
    public void run(PlayerId player, List<Action> actions) {
        Purchase.Paid paid = Purchase.take();
        Bought bought = paid == null ? null : new Bought(player, actions, paid);
        if (!present.test(player)) {
            if (bought != null) {
                actions.stream().filter(ActionService::answersLater).forEach(action -> bought.didNot(null));
            }
            return;
        }
        for (Action action : actions) {
            try {
                switch (action) {
                    case Action.AddEnergy add -> energies.add(player, add.resource(), add.amount());
                    case Action.Bonus bonus -> bonus(player, bonus);
                    case Action.EnterForm enter -> forms.enter(player, enter.formId());
                    case Action.LeaveForm leave -> forms.leave(player);
                    case Action.Signal signal -> progress.signal(player, signal.name(), signal.amount());
                    case Action.Xp xp -> levels.addXp(player, xp.amount());
                    case Action.Summon called -> summon(player, bought, () -> summons.call(player, called.summonId()));
                    case Action.Dismiss dismiss -> summon(player, bought, () -> dismissed(player));
                    case Action.OrderPartners order -> summons.order(player, order.order());
                    case Action.Capture capture -> summon(player, bought, () -> summons.captureRecent(player));
                    case Action.Unlock unlock -> choices.unlock(player, unlock.choiceId());
                    case Action.Offer offer -> offer(player, offer.offerId(), bought);
                    case Action.Standing standing -> standings.accept(player, standing);
                    case Action.Evolve evolve -> weapons.accept(player, evolve);
                    case Action.Release release -> weapons.accept(player, release);
                    case Action.Seal seal -> weapons.accept(player, seal);
                    case Action.Construct construct -> constructs.accept(player, construct);
                    case Action.Design design -> constructs.accept(player, design);
                    case Action.Grab grab -> constructs.accept(player, grab);
                    case Action.Hurl hurl -> constructs.accept(player, hurl);
                    case Action.Claim claim -> uniques.accept(player, claim);
                    case Action.Renounce renounce -> uniques.accept(player, renounce);
                    case Action.Repeat repeat -> {
                        run(player, repeat.actions());
                        for (int time = 1; time < repeat.times(); time++) {
                            later.accept(repeat.every().multipliedBy(time), () -> run(player, repeat.actions()));
                        }
                    }
                    case Action.After after -> later.accept(after.delay(), () -> run(player, after.actions()));
                    case Action.Flag flag -> flags.accept(player, flag);
                    case Action.Discover discover -> travel.accept(player, discover);
                    case Action.Travel journey -> travel.accept(player, journey);
                    case Action.TakeItem take -> inventory.test(player, take);
                    case Action.Age age -> ages.accept(player, age);
                    case Action.Reroll reroll -> rerolls.accept(player, reroll.geneId());
                    case Action.Upgrade upgrade -> upgrading.accept(player);
                    case Action.Train train -> training.accept(player, train.drillId());
                    case Action.Afflict afflict -> afflictions.accept(player, afflict);
                    case Action.Cure cure -> afflictions.accept(player, cure);
                    case Action.If branch ->
                        run(
                                player,
                                facts != null && branch.when().holds(player, facts)
                                        ? branch.then()
                                        : branch.otherwise());
                    case Action.Custom custom -> customs.accept(player, custom);
                    case Action.Respec respec -> progress.respec(player, respec.treeId());
                    case Action.Reveal reveal -> progress.reveal(player, reveal.treeId(), reveal.nodeId());
                    case Action.EnterInstance enter -> instance(player, enter, bought);
                    case Action.LeaveInstance leave -> instance(player, leave, bought);
                    default -> world.run(player, action);
                }
            } catch (RuntimeException e) {
                errors.accept("Could not run " + action + " for " + player.value(), e);
            }
        }
    }

    @Override
    public void on(String signal, List<Action> actions) {
        reactions
                .computeIfAbsent(signal, name -> new java.util.concurrent.CopyOnWriteArrayList<>())
                .add(List.copyOf(actions));
    }

    /** Called for every signal fired: runs the reactions to it. */
    public void onSignal(PlayerId player, String signal) {
        if (signal.startsWith("ability:")) {
            lastUsed.put(player, signal.substring("ability:".length()));
        }
        reactions.getOrDefault(signal, List.of()).forEach(actions -> run(player, actions));
    }

    /**
     * Gives a holder a timed trait bonus that someone else's move put on them.
     *
     * @param holder the player or creature that carries it
     * @param status the trait, its value and how long it lasts
     */
    public void status(PlayerId holder, Action.Bonus status) {
        timed(holder, status, STATUS);
    }

    /**
     * Ends every status others put on a holder.
     *
     * @return how many were ended
     */
    public int dispel(PlayerId holder) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Map<String, Instant> timed = bonuses.get(holder);
                if (timed == null) {
                    return 0;
                }
                List<String> statuses = timed.keySet().stream()
                        .filter(source -> source.startsWith(STATUS))
                        .toList();
                statuses.forEach(source -> {
                    carried.getOrDefault(holder, new HashMap<>()).remove(source);
                    timed.remove(source);
                    give(holder, source);
                });
                return statuses.size();
            }
        }
    }

    private final Map<PlayerId, String> lastUsed = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<PlayerId, Instant> lastHurt = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile java.util.function.Consumer<PlayerId> castBroken = player -> {};

    /** The trait that adds to what a cast of a school does; the school follows, in lower case. */
    public static final String POWER = "helixcore:power:";

    /** The trait that shortens a wind-up, from 0 to 0.9. */
    public static final String CAST_SPEED = "helixcore:cast-speed";

    /** The trait that, above zero, keeps a cast from being broken by a hit. */
    public static final String STEADY = "helixcore:steady-casting";

    /** Called when a holder is hurt: a cast they are winding up is broken. */
    public void hurt(PlayerId holder) {
        lastHurt.put(holder, clock.instant());
    }

    /** @param listener hears a player whose cast was broken */
    public void onCastBroken(java.util.function.Consumer<PlayerId> listener) {
        castBroken = listener;
    }

    @Override
    public void cast(PlayerId player, String school, java.time.Duration windUp, List<Action> actions) {
        Purchase.Paid paid = Purchase.take();
        double power = 1 + powers.trait(player, POWER + school.toLowerCase(java.util.Locale.ROOT));
        List<Action> scaled = power == 1
                ? actions
                : actions.stream().map(action -> scaled(action, power)).toList();
        double faster = Math.max(0, Math.min(0.9, powers.trait(player, CAST_SPEED)));
        java.time.Duration wait = java.time.Duration.ofMillis((long) (windUp.toMillis() * (1 - faster)));
        if (wait.isZero() || wait.isNegative()) {
            Purchase.resume(paid, () -> run(player, scaled));
            return;
        }
        // What answers later at the end of the wind-up settles the purchase then.
        boolean unsettled = paid != null && scaled.stream().anyMatch(ActionService::answersLater);
        if (unsettled) {
            paid.defer();
        }
        Instant began = clock.instant();
        later.accept(wait, () -> {
            Instant hit = lastHurt.get(player);
            if (hit != null && hit.isAfter(began) && powers.trait(player, STEADY) <= 0) {
                castBroken.accept(player);
                if (unsettled) {
                    paid.stands();
                }
            } else {
                Purchase.resume(paid, () -> run(player, scaled));
            }
        });
    }

    // shortcut: only the cast's own damage, bursts and healing grow; actions nested in an if, a repeat or an
    // after keep their numbers. Upgrade when a pack needs a scaled nested action.
    private static Action scaled(Action action, double power) {
        return switch (action) {
            case Action.Damage damage -> new Action.Damage(damage.target(), damage.range(), damage.amount() * power);
            case Action.Heal heal -> new Action.Heal(heal.target(), heal.range(), heal.amount() * power);
            case Action.Burst burst ->
                new Action.Burst(
                        burst.target(),
                        burst.range(),
                        burst.markId(),
                        burst.amount() * power,
                        burst.perStack() * power);
            default -> action;
        };
    }

    /**
     * Gives a player, for a while, the ability another used last.
     *
     * @return the ability copied; empty if the other has used none
     */
    public java.util.Optional<String> copy(PlayerId player, PlayerId from, java.time.Duration time) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                String abilityId = lastUsed.get(from);
                if (abilityId == null) {
                    return java.util.Optional.empty();
                }
                bonuses.computeIfAbsent(player, id -> new HashMap<>())
                        .put(COPIED, clock.instant().plus(time));
                carried.computeIfAbsent(player, id -> new HashMap<>())
                        .put(COPIED, new Contribution.AbilityGrant(abilityId));
                give(player, COPIED);
                return java.util.Optional.of(abilityId);
            }
        }
    }

    private void bonus(PlayerId player, Action.Bonus bonus) {
        timed(player, bonus, BONUS);
    }

    // Kept by source, so a status from someone else and a bonus of one's own on the same trait both stand.
    private void timed(PlayerId player, Action.Bonus bonus, String prefix) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                String source = prefix + bonus.traitId();
                bonuses.computeIfAbsent(player, id -> new HashMap<>())
                        .put(source, clock.instant().plus(bonus.time()));
                Contribution given = new Contribution.TraitBonus(bonus.traitId(), bonus.value());
                carried.computeIfAbsent(player, id -> new HashMap<>()).put(source, given);
                give(player, source);
            }
        }
    }

    // What each timed source gives; a status is given again to a player who comes back before it ends.
    private final Map<PlayerId, Map<String, Contribution>> carried = new HashMap<>();

    /** Gives a player who joined the statuses others put on them that have not run out: leaving cures nothing. */
    public void restore(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Instant now = clock.instant();
                Map<String, Instant> timed = bonuses.getOrDefault(player, Map.of());
                carried.getOrDefault(player, Map.of()).forEach((source, given) -> {
                    Instant until = timed.get(source);
                    if (until != null && now.isBefore(until)) {
                        give(player, source);
                    }
                });
            }
        }
    }

    /** Ends the timed bonuses whose time is up; called every second. */
    public void tick() {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Instant now = clock.instant();
                bonuses.forEach((player, byTrait) -> byTrait.entrySet().removeIf(entry -> {
                    if (now.isBefore(entry.getValue())) {
                        return false;
                    }
                    Map<String, Contribution> kept = carried.get(player);
                    if (kept != null) {
                        kept.remove(entry.getKey());
                    }
                    // Nothing is set for one who is away: their status simply is not there when they come back.
                    if (present.test(player)) {
                        give(player, entry.getKey());
                    }
                    return true;
                }));
                bonuses.values().removeIf(Map::isEmpty);
                carried.values().removeIf(Map::isEmpty);
            }
        }
    }

    /** Drops the timed bonuses of a player who left. */
    public void forget(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                // The statuses others gave stay on the clock; a player's own bonuses end with their visit.
                Map<String, Instant> timed = bonuses.get(player);
                if (timed != null) {
                    timed.keySet().removeIf(source -> !source.startsWith(STATUS));
                    carried.getOrDefault(player, new HashMap<>())
                            .keySet()
                            .removeIf(source -> !source.startsWith(STATUS));
                    if (timed.isEmpty()) {
                        bonuses.remove(player);
                        carried.remove(player);
                    }
                }
                lastUsed.remove(player);
                lastHurt.remove(player);
            }
        }
    }

    /** Drops everything kept for a holder that is gone for good, such as a creature that died. */
    public synchronized void drop(PlayerId holder) {
        bonuses.remove(holder);
        carried.remove(holder);
        lastUsed.remove(holder);
        lastHurt.remove(holder);
    }

    private volatile java.util.function.Predicate<PlayerId> present = holder -> true;

    /**
     * @param present whether a holder is in the game; actions for one who is not are dropped, so a repeat, a
     *     delay or a cast that outlives its player does nothing
     */
    public void present(java.util.function.Predicate<PlayerId> present) {
        this.present = present;
    }

    private void give(PlayerId holder, String source) {
        Later.run(() -> Newest.give(() -> gives(holder, source), gives -> powers.set(holder, source, gives)));
    }

    private synchronized List<Contribution> gives(PlayerId holder, String source) {
        Contribution given = carried.getOrDefault(holder, Map.of()).get(source);
        return given != null && bonuses.getOrDefault(holder, Map.of()).containsKey(source) ? List.of(given) : List.of();
    }

    /**
     * @param healer the player who healed, or {@code null}
     * @param healed the player who was healed, or {@code null}
     * @return whether the healer is credited for it
     */
    public static boolean healedAnother(float before, float after, UUID healer, UUID healed) {
        return after > before && healer != null && healed != null && !healer.equals(healed);
    }

    /** The damage of a burst that took so many stacks of its mark. */
    public static double burst(double amount, double perStack, int stacks) {
        return amount + perStack * stacks;
    }

    /**
     * Whether an entity an action found is one it acts on: living, and the actor only when the actor is the aim.
     *
     * @param actor whether it is the one acting
     * @param living whether it has stats, as dropped items and projectiles do not
     * @param player whether it is a player
     */
    public static boolean reaches(
            net.ofatech.helixcore.domain.model.action.Action.Target target,
            boolean actor,
            boolean living,
            boolean player) {
        return living
                && (target == net.ofatech.helixcore.domain.model.action.Action.Target.SELF || !actor)
                && !(player && target == net.ofatech.helixcore.domain.model.action.Action.Target.CREATURES_AROUND);
    }

    /** One place of a camera shot, which looks at the player's head, and how long it takes to get there. */
    public record Frame(double x, double y, double z, float seconds) {}

    /** The places of a camera shot around {@code (x, y, z)}. */
    public static java.util.List<Frame> shot(String shot, double x, double y, double z, double distance, long millis) {
        double far = Math.max(1, distance);
        float whole = Math.max(0.2f, millis / 1000f);
        return switch (shot) {
            case "orbit" ->
                java.util.stream.IntStream.rangeClosed(0, 4)
                        .mapToObj(step -> {
                            double angle = Math.PI / 2 * step;
                            return new Frame(x + Math.cos(angle) * far, y + 2, z + Math.sin(angle) * far, whole / 4);
                        })
                        .toList();
            case "front" ->
                java.util.List.of(
                        new Frame(x + far, y + 1.8, z, whole / 2), new Frame(x + far / 2, y + 1.7, z, whole / 2));
            case "above" ->
                java.util.List.of(new Frame(x + 1, y + 2, z, whole / 2), new Frame(x + 1, y + 2 + far, z, whole / 2));
            default -> throw new IllegalArgumentException("There is no shot " + shot);
        };
    }

    /** The speed a launch gives: forward along the look, and up. */
    public static double[] launch(double lookX, double lookY, double lookZ, double forward, double up) {
        return new double[] {lookX * forward, lookY * forward + up, lookZ * forward};
    }

    /** A target standing where the actor stands has no way to be pushed. */
    public static boolean pushes(double distance) {
        return distance > 0.01;
    }

    /** A group member is reached up to the range, the edge included. */
    public static boolean inRange(double distance, double range) {
        return distance <= range;
    }

    /** A burst that comes to nothing hits nobody. */
    public static boolean hurts(double burst) {
        return burst > 0;
    }

    /** At least one item is given. */
    public static int given(int quantity) {
        return Math.max(1, quantity);
    }

    /** Marks react in the order of their ids, whatever order they were written in. */
    public static <T> java.util.List<T> inOrder(java.util.Map<String, T> byId) {
        return new java.util.ArrayList<>(new java.util.TreeMap<>(byId).values());
    }
}
