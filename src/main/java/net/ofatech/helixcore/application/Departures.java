package net.ofatech.helixcore.application;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Tells work that runs later whether a player left since it was asked for, also if they are back by now. */
public final class Departures {

    private final Map<PlayerId, Integer> counts = new ConcurrentHashMap<>();

    public void left(PlayerId player) {
        counts.merge(player, 1, Integer::sum);
    }

    /**
     * @return whether the player has not left since this call
     */
    public BooleanSupplier stillHere(PlayerId player) {
        int now = counts.getOrDefault(player, 0);
        return () -> counts.getOrDefault(player, 0) == now;
    }
}
