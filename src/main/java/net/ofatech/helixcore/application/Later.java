package net.ofatech.helixcore.application;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds back what leaves a service (powers, signals, notices) until the locks are released, so that code of ours
 * or of another mod is never called with a lock held. Open it around the locked part:
 *
 * <pre>try (var _ = Later.hold()) { synchronized (this) { ... Later.run(() -> ...); } }</pre>
 *
 * The outermost hold runs everything, also when a service holding its own lock called the one that asked.
 */
public final class Later implements AutoCloseable {

    private static final ThreadLocal<List<Runnable>> HELD = new ThreadLocal<>();

    private final boolean outermost;

    private Later() {
        outermost = HELD.get() == null;
        if (outermost) {
            HELD.set(new ArrayList<>());
        }
    }

    public static Later hold() {
        return new Later();
    }

    /** Runs now if nothing is being held. */
    public static void run(Runnable work) {
        List<Runnable> held = HELD.get();
        if (held == null) {
            work.run();
        } else {
            held.add(work);
        }
    }

    /** Runs a step of a round now. What it throws is thrown once everything held has run; only with a hold. */
    public static void guarded(Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | LinkageError e) {
            run(() -> {
                throw e;
            });
        }
    }

    /** Runs every step, also after one failed. What failed is thrown once they all ran. */
    public static void all(List<Runnable> steps) {
        try (var _ = hold()) {
            steps.forEach(Later::run);
        }
    }

    @Override
    public void close() {
        if (outermost) {
            List<Runnable> held = HELD.get();
            HELD.remove();
            Throwable first = null;
            for (Runnable work : held) {
                try {
                    work.run();
                } catch (RuntimeException | Error e) {
                    // The rest still runs: one listener must not keep powers or another notice from going out.
                    if (first == null) {
                        first = e;
                    } else {
                        first.addSuppressed(e);
                    }
                }
            }
            if (first instanceof RuntimeException e) {
                throw e;
            }
            if (first instanceof Error e) {
                throw e;
            }
        }
    }
}
