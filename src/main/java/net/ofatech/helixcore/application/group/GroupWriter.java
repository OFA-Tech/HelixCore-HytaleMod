package net.ofatech.helixcore.application.group;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.ports.GroupStore;

/**
 * Writes the groups off the callers' threads, one write at a time and always of the newest state, and hands out
 * the events of a change once it is written. Its monitor is never held during a write, so callers never wait for
 * the disk; it takes no other lock.
 */
final class GroupWriter {

    /** How many events wait for a write at most; beyond that the oldest go out unsaved rather than be lost. */
    static final int HELD_EVENTS = 1000;

    private static final Duration AT_STOP = Duration.ofSeconds(2);

    private record Held(long after, Runnable event) {}

    private final GroupStore store;

    // Without a thread of its own, as before the server sets one, a save writes at once.
    private Executor executor = Runnable::run;
    private Duration pause;
    Executor announcer = Runnable::run;
    BiConsumer<String, Throwable> errors = (message, cause) -> {};

    private SavedGroups pending;
    private long asked;
    private long written;
    private boolean busy;
    private boolean stopping;
    private boolean overflowed;
    private boolean gaveUp;
    // The last try failed and was reported.
    private boolean failing;
    private boolean waiting;
    // A flush came while a write was running: if that one fails, try again at once.
    private boolean hurry;
    // Only the retry planned last runs; anything that writes or plans since has taken its place.
    private long retry;
    private Set<String> onDisk;
    private Set<String> writing = Set.of();
    private final Deque<Held> held = new ArrayDeque<>();

    GroupWriter(GroupStore store, SavedGroups loaded) {
        this.store = store;
        onDisk = ids(loaded);
    }

    synchronized void on(Executor thread, Duration retry) {
        executor = thread;
        pause = retry;
    }

    void save(SavedGroups state) {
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
    synchronized boolean mayBeOnDisk(String groupId) {
        return onDisk.contains(groupId) || writing.contains(groupId);
    }

    /** Hands an event to the announcer once everything asked for so far is written. */
    synchronized void after(Runnable event) {
        // A protected save is never written; its events do not wait for that.
        if (written >= asked || !store.writable()) {
            announce(event);
            return;
        }
        held.add(new Held(asked, event));
        if (held.size() > HELD_EVENTS) {
            if (!overflowed) {
                overflowed = true;
                log("The groups are not being saved; group events now go out unsaved", null);
            }
            announce(held.remove().event());
        }
    }

    /** @return whether everything was written within the limit */
    boolean flush(Duration limit) {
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
        while (written < asked && store.writable()) {
            long left = TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime());
            if (left <= 0) {
                // A change after the stop waits holding the groups' lock; with a disk that fails that adds up.
                if (!gaveUp) {
                    gaveUp = true;
                    log("The groups could not be written in time; the stop no longer waits for them", null);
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
        log("Could not save the groups", cause);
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
            SavedGroups next;
            long upTo;
            synchronized (this) {
                next = pending;
                upTo = asked;
                if (next == null) {
                    busy = false;
                    return;
                }
                pending = null;
                writing = ids(next);
                retry++;
            }
            boolean done = false;
            boolean again = false;
            Throwable failed = null;
            try {
                store.save(next);
                done = store.kept();
            } catch (Throwable e) {
                // Whatever it is: a write that ended here would be the last one ever.
                failed = e;
            }
            synchronized (this) {
                writing = Set.of();
                if (done) {
                    onDisk = ids(next);
                    written = upTo;
                    failing = false;
                    release(upTo);
                    continue;
                }
                if (!store.writable()) {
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

    // Only queues it on the announcer's thread, so the order stays that of the changes.
    private void announce(Runnable event) {
        try {
            announcer.execute(event);
        } catch (RejectedExecutionException e) {
            // The server is stopping: nobody is left to tell.
        } catch (Throwable e) {
            log("A group event could not be sent", e);
        }
    }

    private static Set<String> ids(SavedGroups groups) {
        return groups.groups().stream().map(Group::id).collect(Collectors.toSet());
    }
}
