package net.ofatech.helixcore.application.rival;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.Rival.State;
import net.ofatech.helixcore.domain.ports.RivalStore;

/** The rivals there are, and what happens to them. */
public final class RivalService {

    private final Map<UUID, Rival> rivals = new ConcurrentHashMap<>();

    /** No visit outlives the server: a rival that was coming or out is away again. */
    public RivalService(RivalStore store, Clock clock) {
        Collection<Rival> saved = store.load();
        for (Rival rival : saved) {
            if (!(rival.state() instanceof State.Ended)) {
                rivals.put(rival.id(), rival.left(clock.instant()));
            }
        }
        if (!List.copyOf(rivals.values()).containsAll(saved)) {
            store.save(all());
        }
    }

    public List<Rival> all() {
        return new ArrayList<>(rivals.values());
    }

    public List<Rival> of(PlayerId player) {
        return rivals.values().stream()
                .filter(rival -> rival.player().equals(player))
                .toList();
    }

    /**
     * @param body the entity id of a body that carries the rival's id
     * @return whether that body is the rival's own; any other is a leftover and must go
     */
    public boolean belongs(UUID rival, UUID body) {
        Rival known = rivals.get(rival);
        return known != null
                && known.state() instanceof State.Out out
                && out.body().equals(body);
    }
}
