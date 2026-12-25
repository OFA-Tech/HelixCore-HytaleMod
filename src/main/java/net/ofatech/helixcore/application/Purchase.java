package net.ofatech.helixcore.application;

/**
 * Says, on the running thread, that what is about to run was paid for, and how to give the price back. Whoever runs
 * the actions takes it, so that a summon that did not happen is not paid for.
 */
public final class Purchase {

    private static final ThreadLocal<Runnable> CURRENT = new ThreadLocal<>();

    private Purchase() {}

    /** @param giveBack gives the price back; {@code null} when nothing was paid */
    public static void during(Runnable giveBack, Runnable work) {
        Runnable before = CURRENT.get();
        CURRENT.set(giveBack);
        try {
            work.run();
        } finally {
            CURRENT.set(before);
        }
    }

    /** What gives back the price of what is running, or {@code null}. Only the first to ask gets it. */
    public static Runnable take() {
        Runnable giveBack = CURRENT.get();
        CURRENT.remove();
        return giveBack;
    }
}
