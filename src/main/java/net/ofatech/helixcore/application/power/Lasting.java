package net.ofatech.helixcore.application.power;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.Addon;

/**
 * Keeps what addons do to holders in step with what the holders have. What a holder should have is asked again when
 * the work runs, so two quick changes cannot end with the older one. No lock is held while an addon is called.
 */
public final class Lasting {

    /** Runs work on the thread of a holder's world. */
    @FunctionalInterface
    public interface Worlds {

        /**
         * @return false if the holder is in no world, and the work will not run
         */
        boolean run(PlayerId holder, Runnable work);
    }

    /**
     * One thing a holder should have.
     *
     * @param value applied again when it changes
     */
    record Wanted(Addon owner, Object value, Runnable apply, Runnable undo) {}

    // Guarded by this Lasting, except applied, which only the one run that set running touches.
    private static final class State {
        private final Map<String, Wanted> applied = new TreeMap<>();
        private boolean running;
        private boolean pending;
        private boolean again;
        private boolean left;
    }

    private final Function<PlayerId, Map<String, Wanted>> wanted;
    private final Worlds worlds;
    private final Executor away;
    private final Map<PlayerId, State> states = new HashMap<>();
    private final BiConsumer<String, Throwable> errors;
    private final Set<String> slowOnes = ConcurrentHashMap.newKeySet();
    volatile Duration slow = Duration.ofSeconds(5);

    /**
     * @param wanted what a holder should have now, each under a key of its own
     * @param away runs what is left to do for a holder who is in no world
     * @param errors told once of each thing whose undo takes long
     */
    Lasting(
            Function<PlayerId, Map<String, Wanted>> wanted,
            Worlds worlds,
            Executor away,
            BiConsumer<String, Throwable> errors) {
        this.errors = errors;
        this.wanted = wanted;
        this.worlds = worlds;
        this.away = away;
    }

    /** What the holder should have may have changed. */
    void changed(PlayerId holder) {
        worlds.run(holder, () -> run(holder));
    }

    /** The game put the holder back to its defaults: everything is applied again. */
    void reset(PlayerId holder) {
        synchronized (this) {
            State state = states.get(holder);
            if (state != null) {
                state.again = true;
            }
        }
        changed(holder);
    }

    /** The holder is gone: everything is undone, away from the world. */
    void left(PlayerId holder) {
        State state;
        synchronized (this) {
            state = states.get(holder);
            if (state == null) {
                return;
            }
            state.left = true;
            if (state.running) {
                return;
            }
            state.running = true;
        }
        undoAll(holder, state);
    }

    /** Everyone who has something applied. */
    synchronized List<PlayerId> holders() {
        return new ArrayList<>(states.keySet());
    }

    private void run(PlayerId holder) {
        State state;
        boolean again;
        synchronized (this) {
            state = states.computeIfAbsent(holder, id -> new State());
            if (state.running) {
                state.pending = true;
                return;
            }
            state.running = true;
            again = state.again;
            state.again = false;
        }
        try {
            settle(state.applied, wanted.apply(holder), again);
        } finally {
            finish(holder, state);
        }
    }

    private void settle(Map<String, Wanted> applied, Map<String, Wanted> now, boolean again) {
        for (Map.Entry<String, Wanted> had : List.copyOf(applied.entrySet())) {
            Wanted next = now.get(had.getKey());
            if (next == null || next.owner() != had.getValue().owner()) {
                applied.remove(had.getKey());
                undo(had.getKey(), had.getValue());
            }
        }
        now.forEach((key, next) -> {
            Wanted had = applied.put(key, next);
            if (again || had == null || !had.value().equals(next.value())) {
                next.owner().run(next.apply());
            }
        });
    }

    // Watched while it runs: one that never returns would otherwise go unnoticed.
    private void undo(String key, Wanted had) {
        CompletableFuture<Void> done = new CompletableFuture<>();
        done.orTimeout(slow.toMillis(), TimeUnit.MILLISECONDS).whenComplete((ok, late) -> {
            if (late != null && slowOnes.add(had.owner().name() + " " + key)) {
                errors.accept(
                        "Undoing " + key + " of " + had.owner().name()
                                + " takes long; the undos of others who leave wait for it",
                        null);
            }
        });
        try {
            had.owner().run(had.undo());
        } finally {
            done.complete(null);
        }
    }

    // The caller has set running, and it stays set until this is done: a holder who is back already waits for it.
    private void undoAll(PlayerId holder, State state) {
        try {
            away.execute(() -> {
                try {
                    settle(state.applied, Map.of(), false);
                } finally {
                    finish(holder, state);
                }
            });
        } catch (RejectedExecutionException e) {
            // The server is stopping, and what was done to the holder goes with it.
        }
    }

    private void finish(PlayerId holder, State state) {
        boolean more;
        boolean gone;
        synchronized (this) {
            // With nothing applied there is nothing to undo, and the state is dropped below, left and all.
            gone = state.left && !state.applied.isEmpty();
            more = state.pending;
            if (!gone) {
                state.pending = false;
                state.running = false;
                if (state.applied.isEmpty()) {
                    states.remove(holder, state);
                }
            }
        }
        if (gone) {
            undoAll(holder, state);
        } else if (more) {
            // Through the world again: the holder may be in another one by now.
            changed(holder);
        }
    }
}
