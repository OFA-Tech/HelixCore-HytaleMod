package net.ofatech.helixcore.application.power;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.FormsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.ports.Energy;

public final class FormService implements FormsApi {

    private static final String SOURCE = "form";

    private final PowersApi powers;
    private final BiConsumer<PlayerId, String> signal;
    private final Clock clock;
    private final Entries<Form> forms;
    private volatile Energy energy;
    private volatile NeedService.Warnings notices = (player, title, body) -> {};
    private final Map<PlayerId, Held> held = new HashMap<>();
    private final Map<PlayerId, Map<String, Instant>> ready = new HashMap<>();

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

    public List<Form> registered() {
        return forms.values().stream()
                .sorted((a, b) -> a.id().compareTo(b.id()))
                .toList();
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

    private synchronized Result<Form> entering(PlayerId player, String formId) {
        Form form = formId == null ? null : forms.get(formId);
        if (form == null) {
            return Result.failure(Error.notFound("Form.Unknown", "There is no form " + formId + "."));
        }
        Instant now = clock.instant();
        Instant readyAt = ready.getOrDefault(player, Map.of()).get(form.id());
        if (readyAt != null && now.isBefore(readyAt)) {
            long seconds = Math.max(1, Duration.between(now, readyAt).toSeconds());
            return Result.failure(Error.conflict("Form.OnCooldown", form.name() + " is ready in " + seconds + " s."));
        }
        leave(player);
        held.put(player, new Held(form, form.lasts().map(now::plus)));
        switched.change(player, "", form.id());
        powers.set(player, SOURCE, form.gives());
        return Result.success(form);
    }

    @Override
    public synchronized void leave(PlayerId player) {
        Held was = held.remove(player);
        if (was == null) {
            return;
        }
        if (!was.form().cooldown().isZero()) {
            ready.computeIfAbsent(player, id -> new HashMap<>())
                    .put(was.form().id(), clock.instant().plus(was.form().cooldown()));
        }
        switched.change(player, was.form().id(), "");
        powers.set(player, SOURCE, List.of());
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
    public synchronized void tick() {
        Instant now = clock.instant();
        List<PlayerId> over = held.entrySet().stream()
                .filter(entry -> entry.getValue()
                        .until()
                        .filter(until -> !now.isBefore(until))
                        .isPresent())
                .map(Map.Entry::getKey)
                .toList();
        over.forEach(this::leave);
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
        costly.forEach((player, form) -> {
            Cost cost = form.upkeep().get();
            if (bank.available(player, cost.resource()) >= cost.amount()) {
                bank.spend(player, cost.resource(), cost.amount());
                return;
            }
            synchronized (this) {
                if (current(player).filter(form::equals).isPresent()) {
                    leave(player);
                }
            }
            notices.post(player, form.name(), "You cannot hold it any longer.");
        });
    }

    /** Drops what is kept for a player who left: their form and its cooldowns. */
    public synchronized void forget(PlayerId player) {
        held.remove(player);
        ready.remove(player);
    }
}
