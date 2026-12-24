package net.ofatech.helixcore.application.power;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;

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

    /** One registration of an addon. What goes wrong in it is logged once. */
    static final class Owner {

        private final String name;
        private boolean failed;

        /**
         * @param name what it is and whose, for the log
         */
        Owner(String name) {
            this.name = name;
        }

        private synchronized boolean firstFailure() {
            boolean first = !failed;
            failed = true;
            return first;
        }
    }

    /**
     * One thing a holder should have.
     *
     * @param value applied again when it changes
     */
    record Wanted(Owner owner, Object value, Runnable apply, Runnable undo) {}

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
    private final BiConsumer<String, Throwable> errors;
    private final Map<PlayerId, State> states = new HashMap<>();

    /**
     * @param wanted what a holder should have now, each under a key of its own
     * @param away runs what is left to do for a holder who is in no world
     * @param errors receives what an addon threw
     */
    Lasting(
            Function<PlayerId, Map<String, Wanted>> wanted,
            Worlds worlds,
            Executor away,
            BiConsumer<String, Throwable> errors) {
        this.wanted = wanted;
        this.worlds = worlds;
        this.away = away;
        this.errors = errors;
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
            boolean gone;
            synchronized (this) {
                gone = state.left;
            }
            if (gone) {
                undoAll(holder, state);
            } else {
                finish(holder, state);
            }
        }
    }

    private void settle(Map<String, Wanted> applied, Map<String, Wanted> now, boolean again) {
        for (Map.Entry<String, Wanted> had : List.copyOf(applied.entrySet())) {
            Wanted next = now.get(had.getKey());
            if (next == null || next.owner() != had.getValue().owner()) {
                applied.remove(had.getKey());
                call(had.getValue().owner(), had.getValue().undo());
            }
        }
        now.forEach((key, next) -> {
            Wanted had = applied.put(key, next);
            if (again || had == null || !had.value().equals(next.value())) {
                call(next.owner(), next.apply());
            }
        });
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
            // Left while this was finishing, unless this was the undoing itself.
            gone = state.left && !state.applied.isEmpty();
            state.left = false;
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

    private void call(Owner owner, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException | LinkageError e) {
            if (owner.firstFailure()) {
                errors.accept("Something is wrong in " + owner.name + "; this is logged once", e);
            }
        }
    }
}
