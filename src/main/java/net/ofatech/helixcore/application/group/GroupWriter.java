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
            start = !busy;
            busy = true;
            last = stopping;
        }
        if (start) {
            executor.execute(this::write);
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
                errors.accept("The groups are not being saved; group events now go out unsaved", null);
            }
            announce(held.remove().event());
        }
    }

    /** @return whether everything was written within the limit */
    boolean flush(Duration limit) {
        synchronized (this) {
            stopping = true;
            if (written >= asked) {
                return true;
            }
        }
        // Does not wait out the pause before a retry.
        executor.execute(this::write);
        return await(limit);
    }

    private synchronized boolean await(Duration limit) {
        long until = System.nanoTime() + limit.toNanos();
        while (written < asked && store.writable()) {
            long left = TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime());
            if (left <= 0) {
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
            }
            boolean done = false;
            try {
                store.save(next);
                done = store.kept();
            } catch (RuntimeException | LinkageError e) {
                errors.accept("Could not save the groups", e);
            }
            synchronized (this) {
                writing = Set.of();
                if (done) {
                    onDisk = ids(next);
                    written = upTo;
                    release(upTo);
                    continue;
                }
                if (!store.writable()) {
                    release(asked);
                    busy = false;
                    return;
                }
                if (pending == null) {
                    pending = next;
                }
                if (pause == null) {
                    busy = false;
                } else {
                    CompletableFuture.delayedExecutor(pause.toMillis(), TimeUnit.MILLISECONDS, executor)
                            .execute(this::write);
                }
                return;
            }
        }
    }

    private void release(long upTo) {
        while (!held.isEmpty() && held.peek().after() <= upTo) {
            announce(held.remove().event());
        }
        notifyAll();
    }

    // Only queues it on the announcer's thread, so the order stays that of the changes.
    private void announce(Runnable event) {
        try {
            announcer.execute(event);
        } catch (RejectedExecutionException e) {
            // The server is stopping: nobody is left to tell.
        }
    }

    private static Set<String> ids(SavedGroups groups) {
        return groups.groups().stream().map(Group::id).collect(Collectors.toSet());
    }
}
