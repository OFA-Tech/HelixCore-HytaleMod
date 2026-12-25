package net.ofatech.helixcore.application;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Writes one saved thing, the groups or the rivals, off the callers' threads, one write at a time and always of the newest state, and hands out
 * the events of a change once it is written. Its monitor is never held during a write, so callers never wait for
 * the disk; it takes no other lock.
 */
public final class BackgroundWriter<T> {

    /** How many events wait for a write at most; beyond that the oldest go out unsaved rather than be lost. */
    public static final int HELD_EVENTS = 1000;

    private static final Duration AT_STOP = Duration.ofSeconds(2);

    // refused: what happens instead when the write fails; null for what simply waits for the next try.
    private record Held(long after, Runnable event, Runnable refused) {}

    private final String what;
    private final Predicate<T> write;
    private final BooleanSupplier writable;
    private final Function<T, Set<String>> ids;

    // Without a thread of its own, as before the server sets one, a save writes at once.
    private Executor executor = Runnable::run;
    private Duration pause;
    private volatile Executor announcer = Runnable::run;
    private volatile BiConsumer<String, Throwable> errors = (message, cause) -> {};

    private T pending;
    private long asked;
    private long written;
    private boolean busy;
    private boolean stopping;
    private boolean overflowed;
    private boolean gaveUp;
    // The last try failed and was reported.
    private boolean failing;
    // The last try did not write.
    private boolean broken;
    private boolean waiting;
    // A flush came while a write was running: if that one fails, try again at once.
    private boolean hurry;
    // Only the retry planned last runs; anything that writes or plans since has taken its place.
    private long retry;
    private Set<String> onDisk;
    private Set<String> writing = Set.of();
    private final Deque<Held> held = new ArrayDeque<>();

    /**
     * @param what what is written, as the log names it
     * @param write writes a state and says whether it is on disk
     * @param writable false for a save that is never written over
     * @param ids what a state holds, for {@link #mayBeOnDisk}
     * @param loaded what is on disk now
     */
    public BackgroundWriter(
            String what, Predicate<T> write, BooleanSupplier writable, Function<T, Set<String>> ids, T loaded) {
        this.what = what;
        this.write = write;
        this.writable = writable;
        this.ids = ids;
        onDisk = ids.apply(loaded);
    }

    public void announce(Executor to, BiConsumer<String, Throwable> log) {
        announcer = to;
        errors = log;
    }

    /** @return false while the last try did not write */
    public synchronized boolean healthy() {
        return !broken;
    }

    /** @return whether everything asked for is on disk */
    public synchronized boolean written() {
        return written >= asked;
    }

    public synchronized void on(Executor thread, Duration retry) {
        executor = thread;
        pause = retry;
    }

    public void save(T state) {
        boolean start;
        boolean last;
        synchronized (this) {
            pending = state;
            asked++;
            // After a stop there may be no time left to sit out a pause.
            start = !busy || stopping && waiting;
            busy = true;
            waiting &= !start;
            last = stopping && !gaveUp;
        }
        if (start) {
            start();
        }
        // Nothing comes after a stop to write this later.
        if (last) {
            await(AT_STOP);
        }
    }

    /** @return whether a group may be in the save as it is on disk */
    public synchronized boolean mayBeOnDisk(String id) {
        return onDisk.contains(id) || writing.contains(id);
    }

    /** Hands an event to the announcer once everything asked for so far is written. */
    public synchronized void after(Runnable event) {
        // A protected save is never written; its events do not wait for that.
        if (written >= asked || !writable.getAsBoolean()) {
            announce(event);
            return;
        }
        hold(new Held(asked, event, null));
    }

    /**
     * For what may only happen with the state on disk. Answers once, on the announcer's thread: true when everything
     * asked for so far is written, false as soon as the disk refuses.
     */
    public void whenWritten(Consumer<Boolean> then) {
        boolean now;
        synchronized (this) {
            now = written >= asked;
            if (!now && writable.getAsBoolean() && !(broken && (waiting || !busy))) {
                hold(new Held(asked, () -> then.accept(true), () -> then.accept(false)));
                return;
            }
        }
        // Not under the monitor: an announcer that runs at once would run the caller's work inside it.
        announce(() -> then.accept(now));
    }

    // With the monitor held.
    private void hold(Held next) {
        held.add(next);
        if (held.size() > HELD_EVENTS) {
            if (!overflowed) {
                overflowed = true;
                log("The " + what + " are not being saved; what follows a change now goes out unsaved", null);
            }
            Held oldest = held.remove();
            announce(oldest.refused() == null ? oldest.event() : oldest.refused());
        }
    }

    /** @return whether everything was written within the limit */
    public boolean flush(Duration limit) {
        boolean start;
        synchronized (this) {
            stopping = true;
            if (written >= asked) {
                return true;
            }
            // Does not wait out the pause before a retry.
            start = !busy || waiting;
            hurry = !start;
            busy = true;
            waiting = false;
        }
        if (start) {
            start();
        }
        return await(limit);
    }

    private synchronized boolean await(Duration limit) {
        long until = System.nanoTime() + limit.toNanos();
        while (written < asked && writable.getAsBoolean()) {
            long left = TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime());
            if (left <= 0) {
                // A change after the stop waits holding the groups' lock; with a disk that fails that adds up.
                if (!gaveUp) {
                    gaveUp = true;
                    log("The " + what + " could not be written in time; the stop no longer waits for them", null);
                }
                break;
            }
            try {
                wait(left);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return written >= asked;
    }

    private void start() {
        try {
            executor.execute(this::write);
        } catch (Throwable refused) {
            synchronized (this) {
                planRetry();
            }
            report(refused);
        }
    }

    // With the monitor held.
    private void planRetry() {
        if (pause == null) {
            busy = false;
        } else {
            waiting = true;
            long planned = ++retry;
            CompletableFuture.delayedExecutor(pause.toMillis(), TimeUnit.MILLISECONDS)
                    .execute(() -> retry(planned));
        }
    }

    private void retry(long planned) {
        synchronized (this) {
            if (planned != retry || !waiting) {
                return;
            }
            waiting = false;
        }
        start();
    }

    // Once per outage: again only after a write worked.
    private void report(Throwable cause) {
        synchronized (this) {
            if (failing) {
                return;
            }
            failing = true;
        }
        log("Could not save the " + what, cause);
    }

    // A log that fails must not end the writing.
    private void log(String message, Throwable cause) {
        try {
            errors.accept(message, cause);
        } catch (Throwable ignored) {
            // Nobody left to tell.
        }
    }

    private void write() {
        while (true) {
            T next;
            long upTo;
            synchronized (this) {
                next = pending;
                upTo = asked;
                if (next == null) {
                    busy = false;
                    return;
                }
                pending = null;
                writing = ids.apply(next);
                retry++;
            }
            boolean done = false;
            boolean again = false;
            Throwable failed = null;
            try {
                done = write.test(next);
            } catch (Throwable e) {
                // Whatever it is: a write that ended here would be the last one ever.
                failed = e;
            }
            synchronized (this) {
                writing = Set.of();
                broken = !done;
                if (done) {
                    onDisk = ids.apply(next);
                    written = upTo;
                    failing = false;
                    release(upTo);
                    continue;
                }
                refuse();
                if (!writable.getAsBoolean()) {
                    release(asked);
                    busy = false;
                } else {
                    if (pending == null) {
                        pending = next;
                    }
                    again = hurry;
                    hurry = false;
                    if (!again) {
                        planRetry();
                    }
                }
            }
            if (failed != null) {
                report(failed);
            }
            if (!again) {
                return;
            }
        }
    }

    private void release(long upTo) {
        while (!held.isEmpty() && held.peek().after() <= upTo) {
            announce(held.remove().event());
        }
        if (held.isEmpty()) {
            overflowed = false;
        }
        notifyAll();
    }

    // With the monitor held. Taken out first: what is told may hand in more.
    private void refuse() {
        List<Held> refused = held.stream().filter(one -> one.refused() != null).toList();
        held.removeAll(refused);
        refused.forEach(one -> announce(one.refused()));
    }

    // Only queues it on the announcer's thread, so the order stays that of the changes.
    private void announce(Runnable event) {
        try {
            announcer.execute(event);
        } catch (RejectedExecutionException e) {
            // The server is stopping: nobody is left to tell.
        } catch (Throwable e) {
            log("What follows a saved change of the " + what + " failed", e);
        }
    }
}
