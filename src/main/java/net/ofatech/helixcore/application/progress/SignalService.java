package net.ofatech.helixcore.application.progress;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.SignalsApi;
import net.ofatech.helixcore.application.Addon;

/** Tells the code of other mods about signals, with a limit on how much may wait for them. */
public final class SignalService implements SignalsApi {

    /** How many events may wait, the one being told included. */
    static final int MOST = 1024;

    /** What is known about a signal besides its name; every part may be missing. */
    public record Details(
            @Nullable PlayerId other,
            @Nullable String what,
            @Nullable Double damage,
            @Nullable String cause,
            @Nullable String item) {

        public static final Details NONE = new Details(null, null, null, null, null);
    }

    private record Told(
            String name,
            PlayerId player,
            int amount,
            Optional<PlayerId> other,
            Optional<String> what,
            OptionalDouble damage,
            Optional<String> cause,
            Optional<String> item)
            implements Event {}

    // Compared by identity: one mod may listen to one signal twice.
    private static final class Listening {
        private final String modId;
        private final String signal;
        private final Consumer<Event> listener;
        private final Addon addon;

        private Listening(String modId, String signal, Consumer<Event> listener, Addon addon) {
            this.modId = modId;
            this.signal = signal;
            this.listener = listener;
            this.addon = addon;
        }
    }

    private final Executor thread;
    private final LongSupplier nanos;
    private final BiConsumer<String, Throwable> errors;
    private final List<Listening> all = new CopyOnWriteArrayList<>();

    // Guarded by this, as everything below: how long each mod took since nothing last waited.
    private final Map<String, Long> spent = new HashMap<>();
    private final Set<String> named = new HashSet<>();
    private int waiting;
    private String running;
    private long since;

    /**
     * @param thread runs one thing at a time, in order, and nothing else
     * @param nanos the time, for finding the mod that holds the others up
     */
    public SignalService(Executor thread, LongSupplier nanos, BiConsumer<String, Throwable> errors) {
        this.thread = thread;
        this.nanos = nanos;
        this.errors = errors;
    }

    @Override
    public Subscription listen(String modId, String signal, Consumer<Event> listener) {
        Guard.notNull(modId, "modId");
        Guard.notNull(signal, "signal");
        Guard.notNull(listener, "listener");
        Listening added = new Listening(
                modId, signal, listener, new Addon("the listener of " + modId + " to the signal " + signal, errors));
        all.add(added);
        return () -> all.remove(added);
    }

    /** Whether any mod listens, for whoever would have to gather the details first. */
    public boolean listens(String signal) {
        return all.stream().anyMatch(one -> one.signal.equals(signal));
    }

    /** Queues an event for whoever listens to its name; never waits. */
    public void tell(PlayerId player, String signal, int amount, Details details) {
        List<Listening> listeners =
                all.stream().filter(one -> one.signal.equals(signal)).toList();
        if (listeners.isEmpty()) {
            return;
        }
        String slowest = null;
        synchronized (this) {
            if (waiting < MOST) {
                waiting++;
            } else {
                slowest = slowest();
                if (slowest == null || !named.add(slowest)) {
                    return;
                }
            }
        }
        if (slowest != null) {
            errors.accept(
                    "The signal listeners of " + slowest + " are too slow: " + MOST
                            + " events wait, and new ones are not told to any mod. This is logged once",
                    null);
            return;
        }
        Event event = new Told(
                signal,
                player,
                amount,
                Optional.ofNullable(details.other()),
                Optional.ofNullable(details.what()),
                details.damage() == null ? OptionalDouble.empty() : OptionalDouble.of(details.damage()),
                Optional.ofNullable(details.cause()),
                Optional.ofNullable(details.item()));
        try {
            thread.execute(() -> {
                try {
                    listeners.forEach(one -> hear(one, event));
                } finally {
                    done();
                }
            });
        } catch (RejectedExecutionException e) {
            // The server is stopping.
            done();
        }
    }

    private void hear(Listening one, Event event) {
        if (!all.contains(one)) {
            return;
        }
        synchronized (this) {
            running = one.modId;
            since = nanos.getAsLong();
        }
        try {
            one.addon.run(() -> one.listener.accept(event));
        } finally {
            synchronized (this) {
                spent.merge(one.modId, nanos.getAsLong() - since, Long::sum);
                running = null;
            }
        }
    }

    private synchronized void done() {
        waiting--;
        if (waiting == 0) {
            spent.clear();
        }
    }

    // One that never ends has not been added up yet, so the time of the running one counts too.
    @Nullable
    private String slowest() {
        Map<String, Long> times = new HashMap<>(spent);
        if (running != null) {
            times.merge(running, nanos.getAsLong() - since, Long::sum);
        }
        return times.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(null);
    }
}
