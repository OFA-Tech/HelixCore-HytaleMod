package net.ofatech.helixcore.domain.model.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What makes a room a home: the block that marks one, how big it may be, and what must stand in it. The way
 * Terraria judges a house, in three dimensions.
 *
 * @param marker the id of the block a player places to make the room around it their home; empty turns homes
 *     off
 * @param smallest the fewest blocks of air a room may have
 * @param largest the most; a space that goes on past it is not closed
 * @param needs what must be in the room or in its walls
 */
public record HomeRules(String marker, int smallest, int largest, List<Need> needs) {

    /** No home block is set: nobody can make a home. A door and a light, once one is. */
    public static final HomeRules OFF = new HomeRules(
            "",
            12,
            1500,
            List.of(
                    new Need("a door", List.of("Door"), 1),
                    new Need("a light", List.of("Torch", "Lantern", "Candle", "Lamp", "Brazier"), 1)));

    /**
     * One thing a room needs.
     *
     * @param name what players read, such as {@code a door}
     * @param blocks parts of block ids that count as it, such as {@code Door}; capitals do not matter
     * @param count how many of them the room needs
     */
    public record Need(String name, List<String> blocks, int count) {

        public Need {
            blocks = List.copyOf(blocks);
        }
    }

    /**
     * What a look at a room found.
     *
     * @param cells every block of air reached from the home block, as {@link Home#key}
     * @param blocks how many of each kind of block stand in the room or make its walls, by block id
     * @param closed whether the air ended before the largest size was passed
     * @param radius how far the room reaches from the home block along any axis
     */
    public record Room(Set<Long> cells, Map<String, Integer> blocks, boolean closed, int radius) {}

    public HomeRules {
        needs = List.copyOf(needs);
    }

    public HomeRules withMarker(String blockId) {
        return new HomeRules(blockId, smallest, largest, needs);
    }

    /**
     * @return what the room lacks to be a home, each as a few words for the player; empty for a room that is
     *     one
     */
    public List<String> missing(Room room) {
        List<String> missing = new ArrayList<>();
        if (!room.closed()) {
            missing.add("walls all round, a floor and a roof (it is open somewhere)");
            return missing;
        }
        if (room.cells().size() < smallest) {
            missing.add("more room (" + room.cells().size() + " of " + smallest + " blocks of space)");
        }
        for (Need need : needs) {
            int found = 0;
            for (Map.Entry<String, Integer> block : room.blocks().entrySet()) {
                String id = block.getKey().toLowerCase(Locale.ROOT);
                if (need.blocks().stream().anyMatch(part -> id.contains(part.toLowerCase(Locale.ROOT)))) {
                    found += block.getValue();
                }
            }
            if (found < need.count()) {
                missing.add(need.count() == 1 ? need.name() : need.name() + " (" + found + " of " + need.count() + ")");
            }
        }
        return missing;
    }
}
