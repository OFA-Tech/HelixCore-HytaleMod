package net.ofatech.helixcore.application.hud;

import java.util.function.Supplier;

/** Slow work that holds something until it has run, and so must be told when it never will. */
public interface Droppable extends Supplier<String> {

    void dropped();

    /** Releases what the work holds, if it holds anything. Only for work that will not run. */
    static void drop(Supplier<?> work) {
        if (work instanceof Droppable held) {
            held.dropped();
        }
    }
}
