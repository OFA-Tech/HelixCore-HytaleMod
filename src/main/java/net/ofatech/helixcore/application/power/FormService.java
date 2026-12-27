package net.ofatech.helixcore.application.power;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.FormsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.model.power.FormSave;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.StateStore;

public final class FormService implements FormsApi {

    private static final String SOURCE = "form";

    private final PowersApi powers;
    private final BiConsumer<PlayerId, String> signal;
    private static final Duration ASK_AGAIN = Duration.ofSeconds(5);

    private final Clock clock;
    private final Entries<Form> forms;
    private volatile Energy energy;
    private volatile NeedService.Warnings notices = (player, title, body) -> {};
    private final Map<PlayerId, Held> held = new HashMap<>();
    private final Map<PlayerId, Map<String, Instant>> ready = new HashMap<>();
    // Who has been in a world since they joined, and was given their kept form if there was one.
    private final Set<PlayerId> arrived = new HashSet<>();
    // Who is connected and has not started leaving: work queued for a player can still run after they left.
    private final Set<PlayerId> present = new HashSet<>();
    // When to ask again about a kept form whose condition had no answer.
    private final Map<PlayerId, Instant> again = new HashMap<>();
    private final Set<String> missing = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private Instant write = Instant.MIN;
    private volatile PlayerFacts facts;
    private volatile AbilityService abilities;
    private volatile BiConsumer<String, Throwable> errors = (message, error) -> {};
    private volatile StateStore<FormSave> store = new StateStore<>() {
        @Override
        public FormSave load(PlayerId player) {
            return FormSave.NONE;
        }

        @Override
        public void save(PlayerId player, FormSave state) {}
    };
    /** The form a player is in and when it ends by itself, if it does. */
    private record Held(Form form, Optional<Instant> until) {}

    /**
     * @param powers where a form's contributions go
     * @param signal receives {@code form:<id>} when a player enters a form
     * @param clock the time
     */
    public FormService(Tables tables, PowersApi powers, BiConsumer<PlayerId, String> signal, Clock clock) {
        forms = new Entries<>(tables, "forms", "Forms");
        this.powers = powers;
        this.signal = signal;
        this.clock = clock;
    }

    @Override
    public Subscription register(String modId, int priority, Form form) {
        return forms.put(modId, priority, Guard.notNull(form, "form").id(), form);
    }

    @Override
    public List<Form> registered() {
        return forms.values().stream()
                .sorted((a, b) -> a.id().compareTo(b.id()))
                .toList();
    }

    /** Where {@link #learned} reads the abilities from; nothing is learned before this is set. */
    public void learnFrom(AbilityService abilities) {
        this.abilities = abilities;
    }

    // Holds no lock of its own: asking what a player owns takes the abilities' one.
    @Override
    public List<Learned> learned(PlayerId player) {
        AbilityService from = abilities;
        if (from == null) {
            return List.of();
        }
        Map<String, String> entering = new HashMap<>();
        from.registered().stream()
                .filter(ability -> from.owns(player, ability.id()))
                .forEach(ability -> ability.entersForm().forEach(form -> entering.putIfAbsent(form, ability.id())));
        return registered().stream()
                .filter(form -> entering.containsKey(form.id()))
                .map(form -> new Learned(form, entering.get(form.id())))
                .toList();
    }

    /**
     * @return how long until this player may enter the form again; empty if now
     */
    public synchronized Optional<Duration> cooling(PlayerId player, String formId) {
        Instant readyAt = ready.getOrDefault(player, Map.of()).get(formId);
        // The cooldown of a kept form is also saved, so leaving the server does not skip it.
        Long savedAt = store.load(player).ready().get(formId);
        if (savedAt != null && (readyAt == null || readyAt.toEpochMilli() < savedAt)) {
            readyAt = Instant.ofEpochMilli(savedAt);
        }
        Instant now = clock.instant();
        return readyAt != null && now.isBefore(readyAt)
                ? Optional.of(Duration.between(now, readyAt))
                : Optional.empty();
    }

    @Override
    public Result<Form> enter(PlayerId player, String formId) {
        Result<Form> entered = entering(player, formId);
        // After the lock is let go: what hears the signal may want a lock whose holder wants this one.
        if (entered.isSuccess()) {
            signal.accept(player, "form:" + entered.value().id());
        }
        return entered;
    }

    private Result<Form> entering(PlayerId player, String formId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Form form = formId == null ? null : forms.get(formId);
                if (form == null) {
                    return Result.failure(Error.notFound(
                            "Form.Unknown",
                            Text.key("helixcore.refusal.form_unknown", "There is no form {name}.")
                                    .with("name", formId)));
                }
                Instant now = clock.instant();
                Optional<Duration> cooling = cooling(player, form.id());
                if (cooling.isPresent()) {
                    long seconds = Math.max(1, cooling.get().toSeconds());
                    return Result.failure(Error.conflict(
                            "Form.OnCooldown",
                            Text.key("helixcore.refusal.form_on_cooldown", "{name} is ready in {seconds} s.")
                                    .with("name", form.name(), "seconds", seconds)));
                }
                leave(player);
                Held next = new Held(form, form.lasts().map(now::plus));
                held.put(player, next);
                // Another form replaces a saved one, even one that waits for its mod.
                if (form.kept().isPresent()) {
                    keep(player, next);
                } else if (store.load(player).form() != null) {
                    unkeep(player, null, null);
                }
                Later.run(() -> switched.change(player, "", form.id()));
                give(player);
                return Result.success(form);
            }
        }
    }

    @Override
    public void leave(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Held was = held.remove(player);
                if (was == null) {
                    return;
                }
                if (!was.form().cooldown().isZero()) {
                    ready.computeIfAbsent(player, id -> new HashMap<>())
                            .put(
                                    was.form().id(),
                                    clock.instant().plus(was.form().cooldown()));
                }
                if (was.form().kept().isPresent()) {
                    unkeep(player, was.form(), clock.instant());
                }
                takeAway(player, was);
            }
        }
    }

    private void takeAway(PlayerId player, Held was) {
        Later.run(() -> switched.change(player, was.form().id(), ""));
        give(player);
    }

    // Saves the form a player is in, with the time it still holds.
    private void keep(PlayerId player, Held form) {
        Instant now = clock.instant();
        Long left = form.until()
                .map(until -> Duration.between(now, until).toMillis())
                .orElse(null);
        store.save(player, new FormSave(form.form().id(), left, now.toEpochMilli(), cooling(store.load(player), now)));
    }

    /**
     * Saves that no form is kept.
     *
     * @param left a kept form that ended, whose cooldown is saved too; or {@code null}
     * @param when when it ended
     */
    private void unkeep(PlayerId player, Form left, Instant when) {
        Map<String, Long> cooling = cooling(store.load(player), clock.instant());
        if (left != null && !left.cooldown().isZero()) {
            cooling.put(left.id(), when.plus(left.cooldown()).toEpochMilli());
        }
        store.save(player, new FormSave(null, null, 0, cooling));
    }

    private static Map<String, Long> cooling(FormSave saved, Instant now) {
        Map<String, Long> still = new HashMap<>(saved.ready());
        still.values().removeIf(end -> end <= now.toEpochMilli());
        return still;
    }

    /**
     * Saves the kept forms of players and gives them back.
     *
     * @param store what is saved of each player
     * @param facts what the condition of a kept form asks
     * @param errors receives what went wrong while giving a form back
     */
    public void keeping(StateStore<FormSave> store, PlayerFacts facts, BiConsumer<String, Throwable> errors) {
        this.store = store;
        this.facts = facts;
        this.errors = errors;
    }

    /** A player connected. Only such a player is given a kept form. */
    public synchronized void joined(PlayerId player) {
        present.add(player);
    }

    /** Asks again about kept forms whose condition had no answer; called every second. */
    public void askAgain(BiConsumer<PlayerId, Runnable> onWorld) {
        List<PlayerId> due;
        synchronized (this) {
            Instant now = clock.instant();
            due = again.entrySet().stream()
                    .filter(entry -> !now.isBefore(entry.getValue()))
                    .map(Map.Entry::getKey)
                    .toList();
            due.forEach(again::remove);
        }
        due.forEach(player -> onWorld.accept(player, () -> restore(player)));
    }

    /** A player is leaving the server: a kept form is saved as it is, and any other one ends. */
    public void suspend(PlayerId player) {
        try (var _ = Later.hold()) {
            try (var _ = Later.hold()) {
                synchronized (this) {
                    present.remove(player);
                    again.remove(player);
                    Held was = held.get(player);
                    if (was == null) {
                        return;
                    }
                    Instant now = clock.instant();
                    boolean over =
                            was.until().filter(until -> !now.isBefore(until)).isPresent();
                    if (over || was.form().kept().isEmpty()) {
                        leave(player);
                        return;
                    }
                    keep(player, was);
                    held.remove(player);
                    takeAway(player, was);
                }
            }
        }
    }

    /**
     * A player is in a world. The first time after they joined, their kept form is given again if its condition
     * holds; called on that world's thread.
     */
    public void entered(PlayerId player) {
        synchronized (this) {
            if (!present.contains(player) || !arrived.add(player)) {
                return;
            }
        }
        restore(player);
    }

    private void restore(PlayerId player) {
        FormSave saved;
        Form form;
        synchronized (this) {
            if (!present.contains(player) || !arrived.contains(player) || held.containsKey(player)) {
                return;
            }
            saved = store.load(player);
            if (saved.form() == null) {
                return;
            }
            form = forms.get(saved.form());
            if (form != null && form.kept().isEmpty()) {
                unkeep(player, null, null);
                return;
            }
        }
        if (form == null) {
            if (missing.add(saved.form())) {
                errors.accept(
                        "The form " + saved.form() + " is saved for a player but no mod has it now; it is kept", null);
            }
            return;
        }
        // Outside the lock: the condition may ask the world.
        Optional<Boolean> holds;
        try {
            holds = form.kept().get().ask(player, facts);
        } catch (RuntimeException | LinkageError e) {
            errors.accept("Could not ask whether " + form.id() + " still holds", e);
            return;
        }
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!present.contains(player)
                        || !arrived.contains(player)
                        || held.containsKey(player)
                        || !store.load(player).equals(saved)) {
                    return;
                }
                if (holds.isEmpty()) {
                    again.put(player, clock.instant().plus(ASK_AGAIN));
                    return;
                }
                if (!holds.get()) {
                    unkeep(player, form, Instant.ofEpochMilli(saved.at()));
                    return;
                }
                Instant now = clock.instant();
                Optional<Instant> until = form.lasts()
                        .map(full -> now.plus(saved.left() == null ? full : Duration.ofMillis(saved.left())));
                held.put(player, new Held(form, until));
                Later.run(() -> switched.change(player, "", form.id()));
                give(player);
            }
        }
    }

    private void give(PlayerId player) {
        Later.run(() -> Newest.give(() -> gives(player), gives -> powers.set(player, SOURCE, gives)));
    }

    private synchronized List<Contribution> gives(PlayerId player) {
        Held now = held.get(player);
        return now == null ? List.of() : now.form().gives();
    }

    /** Hears a player going from one form to another; the empty id is no form. */
    @FunctionalInterface
    public interface Switched {
        void change(PlayerId player, String from, String to);
    }

    private volatile Switched switched = (player, from, to) -> {};

    public void onSwitch(Switched listener) {
        switched = listener;
    }

    @Override
    public synchronized Optional<Form> current(PlayerId player) {
        return Optional.ofNullable(held.get(player)).map(Held::form);
    }

    @Override
    public synchronized Optional<Duration> remaining(PlayerId player) {
        return Optional.ofNullable(held.get(player))
                .flatMap(Held::until)
                .map(until -> Duration.between(clock.instant(), until));
    }

    /** Ends the forms whose time is up; called every second. */
    public void tick() {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Instant now = clock.instant();
                List<PlayerId> over = held.entrySet().stream()
                        .filter(entry -> entry.getValue()
                                .until()
                                .filter(until -> !now.isBefore(until))
                                .isPresent())
                        .map(Map.Entry::getKey)
                        .toList();
                over.forEach(this::leave);
                // So a crash gives at most a minute too much.
                if (!now.isBefore(write)) {
                    write = now.plus(Duration.ofMinutes(1));
                    held.forEach((player, form) -> {
                        if (form.form().kept().isPresent()) {
                            keep(player, form);
                        }
                    });
                }
            }
        }
    }

    /**
     * Lets forms cost something to hold.
     *
     * @param energy pays the upkeep
     * @param notices tells a player whose form ended because it could not be paid
     */
    public void upkeep(Energy energy, NeedService.Warnings notices) {
        this.energy = energy;
        this.notices = notices;
    }

    /** Called every second, after {@link #tick}: each held form that costs something is paid for, or ends. */
    public void pay() {
        pay((player, work) -> work.run());
    }

    /**
     * {@link #pay()} with each player's share run by {@code runner}; the game gives it that player's world thread, so
     * one world is never waited for after another.
     */
    public void pay(BiConsumer<PlayerId, Runnable> runner) {
        Energy bank = energy;
        if (bank == null) {
            return;
        }
        // Looked at under the lock, paid outside it: asking an energy may wait for the world thread, and that
        // thread enters forms.
        Map<PlayerId, Form> costly = new HashMap<>();
        synchronized (this) {
            held.forEach((player, form) -> {
                if (form.form().upkeep().isPresent()) {
                    costly.put(player, form.form());
                }
            });
        }
        costly.forEach((player, form) -> runner.accept(player, () -> {
            try {
                pay(bank, player, form);
            } catch (RuntimeException e) {
                errors.accept("Could not take the upkeep of " + form.id() + " from " + player.value(), e);
            }
        }));
    }

    private void pay(Energy bank, PlayerId player, Form form) {
        synchronized (this) {
            // Queued for their world: the form may have ended meanwhile.
            if (current(player).filter(form::equals).isEmpty()) {
                return;
            }
        }
        Cost cost = form.upkeep().get();
        if (bank.spend(player, cost.resource(), cost.amount())) {
            return;
        }
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (current(player).filter(form::equals).isPresent()) {
                    leave(player);
                }
            }
        }
        notices.post(
                player,
                form.name(),
                Refusals.said(player, Text.key("helixcore.answer.cannot_hold", "You cannot hold it any longer.")));
    }

    /** Drops what is kept for a player who left: their form and its cooldowns. */
    public synchronized void forget(PlayerId player) {
        held.remove(player);
        ready.remove(player);
        arrived.remove(player);
        again.remove(player);
    }
}
