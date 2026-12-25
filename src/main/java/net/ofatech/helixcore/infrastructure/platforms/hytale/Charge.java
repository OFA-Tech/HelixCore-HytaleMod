package net.ofatech.helixcore.infrastructure.platforms.hytale;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;

// What taking an energy from a player decides without Hytale.
final class Charge {

    // Who was logged since their world last answered.
    private final Set<PlayerId> told = ConcurrentHashMap.newKeySet();
    private final Consumer<String> log;

    Charge(Consumer<String> log) {
        this.log = log;
    }

    void forget(PlayerId player) {
        told.remove(player);
    }

    static boolean covers(double has, double amount) {
        return has >= amount;
    }

    /**
     * @param attempt one look for the player and the charge on their world; null when they were not there, so that
     *     someone who changed world meanwhile is looked for again
     */
    boolean take(PlayerId player, Supplier<Boolean> attempt) {
        Boolean taken = attempt.get();
        if (taken == null) {
            taken = attempt.get();
        }
        if (taken != null) {
            told.remove(player);
        } else if (told.add(player)) {
            log.accept("An energy of " + player.value() + " could not be changed because their world did not answer.");
        }
        return Boolean.TRUE.equals(taken);
    }
}
