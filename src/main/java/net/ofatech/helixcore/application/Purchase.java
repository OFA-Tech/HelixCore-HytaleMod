package net.ofatech.helixcore.application;

/**
 * Says, on the running thread, that what is about to run was paid for. Whoever runs the actions may take it, to give
 * the price back for a summon that did not happen and to count the purchase only once the price stands.
 */
public final class Purchase {

    private static final ThreadLocal<Paid> CURRENT = new ThreadLocal<>();

    private Purchase() {}

    /** One paid run. Whoever {@link #defer}s it ends it with one of {@link #giveBack} or {@link #stands}. */
    public static final class Paid {

        private final Runnable giveBack;
        private final Runnable stands;
        private volatile boolean deferred;

        private Paid(Runnable giveBack, Runnable stands) {
            this.giveBack = giveBack;
            this.stands = stands;
        }

        public void defer() {
            deferred = true;
        }

        /** A price given back is never counted. */
        public void giveBack() {
            defer();
            giveBack.run();
        }

        public void stands() {
            stands.run();
        }
    }

    /**
     * @param giveBack gives the price back
     * @param stands counts the purchase; runs after {@code work} unless it was deferred
     */
    public static void during(Runnable giveBack, Runnable stands, Runnable work) {
        Paid paid = new Paid(giveBack, stands);
        resume(paid, work);
        if (!paid.deferred) {
            paid.stands();
        }
    }

    /** Runs more work of a purchase that was taken and deferred. */
    public static void resume(Paid paid, Runnable work) {
        Paid before = CURRENT.get();
        CURRENT.set(paid);
        try {
            work.run();
        } finally {
            CURRENT.set(before);
        }
    }

    /** What was paid for what is running, or {@code null}. Only the first to ask gets it. */
    public static Paid take() {
        Paid paid = CURRENT.get();
        CURRENT.remove();
        return paid;
    }
}
