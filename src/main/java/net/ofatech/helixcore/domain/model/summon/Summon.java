package net.ofatech.helixcore.domain.model.summon;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A creature a player can keep and call to their side: a shadow soldier, a familiar, a pet. A player owns a number
 * of each kind and calls them out one at a time.
 *
 * @param id unique id, for example {@code mymod:shadow-knight}
 * @param name the name players see
 * @param role the game's NPC role that is spawned for it
 * @param capturedFrom the NPC role whose death lets the killer capture one, as a shadow is raised from the fallen;
 *     empty for summons only given through the API
 * @param max the most of this kind one player can own
 */
public record Summon(String id, String name, String role, Optional<String> capturedFrom, int max) {

    /**
     * What is saved about one player's summons.
     *
     * @param owned how many of each kind they own, by summon id
     */
    public record State(Map<String, Integer> owned) {

        public static final State EMPTY = new State(Map.of());

        public State {
            // Gson leaves a missing field null.
            owned = owned == null ? Map.of() : Map.copyOf(owned);
        }

        public State with(String summonId, int count) {
            Map<String, Integer> next = new HashMap<>(owned);
            next.put(summonId, count);
            return new State(next);
        }
    }

    public Summon {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notBlank(role, "role");
        Guard.notNull(capturedFrom, "capturedFrom");
        if (max < 1) {
            throw new DomainException("Summon " + id + " needs a maximum of at least one");
        }
    }
}
