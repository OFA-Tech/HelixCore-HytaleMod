package net.ofatech.helixcore.domain.model.tribe;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which cells of the world have had their answer, and which still wait for one.
 *
 * @param decided cells that never get another camp
 */
public record Cells(Set<String> decided, Map<String, Waiting> waiting) {

    /** @param plants written down when the land was new; null until then */
    public record Waiting(String world, int x, int z, List<Plant> plants) {

        public Waiting {
            plants = plants == null ? null : List.copyOf(plants);
        }
    }

    public static final Cells NONE = new Cells(Set.of(), Map.of());

    public Cells {
        decided = Set.copyOf(decided);
        waiting = Map.copyOf(waiting);
    }
}
