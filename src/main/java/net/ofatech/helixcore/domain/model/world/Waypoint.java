package net.ofatech.helixcore.domain.model.world;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.ability.Cost;

/**
 * A place a player can travel to once they have found it: a town's gate, a labyrinth's door, a home.
 *
 * @param id unique id, such as {@code mymod:floor-1-town}
 * @param name what players see
 * @param world the game world it is in; empty for the world the traveller is in
 * @param x where it is
 * @param y where it is
 * @param z where it is
 * @param fee what the journey costs; empty for a free one
 * @param known whether every player has it from the start, with nothing to find
 */
public record Waypoint(
        String id, String name, String world, double x, double y, double z, Optional<Cost> fee, boolean known) {

    public Waypoint {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notNull(world, "world");
        Guard.notNull(fee, "fee");
    }

    /**
     * A place that is somebody's: the warp of a teleporter a player set down. Only its maker and those the
     * maker stands with can travel to it.
     *
     * @param place the place
     * @param owner the name of the player who made it, as the game keeps it
     */
    public record Owned(Waypoint place, String owner) {}

    /**
     * What is saved about one player's travels.
     *
     * @param found the ids of the places they have found
     */
    public record State(Set<String> found) {

        public static final State EMPTY = new State(Set.of());

        public State {
            // Gson leaves a missing field null.
            found = found == null ? Set.of() : Set.copyOf(found);
        }

        public State with(String waypointId) {
            Set<String> next = new HashSet<>(found);
            next.add(waypointId);
            return new State(next);
        }
    }
}
