package net.ofatech.helixcore.infrastructure.platforms.hytale;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

// What taking an energy from a player decides without Hytale.
final class Charge {

    private final AtomicBoolean told = new AtomicBoolean();
    private final Consumer<String> log;

    Charge(Consumer<String> log) {
        this.log = log;
    }

    static boolean covers(double has, double amount) {
        return has >= amount;
    }

    /**
     * @param attempt one look for the player and the charge on their world; null when they were not there, so that
     *     someone who changed world meanwhile is looked for again
     */
    boolean take(Supplier<Boolean> attempt) {
        Boolean taken = attempt.get();
        if (taken == null) {
            taken = attempt.get();
        }
        if (taken == null && !told.getAndSet(true)) {
            log.accept("An energy could not be taken because its player's world did not answer; nothing was given.");
        }
        return Boolean.TRUE.equals(taken);
    }
}
