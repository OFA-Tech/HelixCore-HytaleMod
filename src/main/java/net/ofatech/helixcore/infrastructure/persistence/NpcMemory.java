package net.ofatech.helixcore.infrastructure.persistence;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.ports.StateStore;

/**
 * Keeps what NPCs hold in memory only and passes players through to their saved data. Without it an NPC that
 * holds powers would be written into the players' data under its entity id.
 *
 * @param <T> the feature's state
 */
public final class NpcMemory<T> implements StateStore<T> {

    private final StateStore<T> players;
    private final Predicate<PlayerId> npc;
    private final T empty;
    private final Map<PlayerId, T> memory = new ConcurrentHashMap<>();

    /**
     * @param players where players' state is saved
     * @param npc whether a holder is an NPC
     * @param empty the state of an NPC that holds nothing yet
     */
    public NpcMemory(StateStore<T> players, Predicate<PlayerId> npc, T empty) {
        this.players = players;
        this.npc = npc;
        this.empty = empty;
    }

    @Override
    public T load(PlayerId holder) {
        return npc.test(holder) || memory.containsKey(holder)
                ? memory.getOrDefault(holder, empty)
                : players.load(holder);
    }

    @Override
    public void save(PlayerId holder, T state) {
        // Also true for an NPC that has just left the world, whose last save must not reach the players' data.
        if (npc.test(holder) || memory.containsKey(holder)) {
            memory.put(holder, state);
        } else {
            players.save(holder, state);
        }
    }

    /** Drops what was kept for an NPC that left the world. */
    public void forget(PlayerId holder) {
        memory.remove(holder);
    }
}
