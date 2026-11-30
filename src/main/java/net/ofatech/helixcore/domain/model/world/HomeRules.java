package net.ofatech.helixcore.domain.model.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What makes a house: which blocks are beds and doors, how big a room may be, and what must stand in it. The
 * way Terraria judges a house, in three dimensions: a bed in a closed room makes it a home, and every closed
 * room joined to it by a door is part of the same house.
 *
 * <p>Blocks are named by a word of their id: {@code Bed} matches {@code Furniture_Crude_Bed} and not
 * {@code Rock_Bedrock}, {@code Door} matches {@code Furniture_Ancient_Door} and not a trapdoor.
 *
 * @param beds words of the ids of the blocks that make a room a home; none turns homes off
 * @param doors words of the ids of the blocks that join one room of a house to the next
 * @param smallest the fewest blocks of air a house may have
 * @param largest the most blocks of air one room may have; a space that goes on past it is not closed
 * @param rooms the most rooms one house may have
 * @param needs what must be in the house or in its walls
 */
public record HomeRules(List<String> beds, List<String> doors, int smallest, int largest, int rooms, List<Need> needs) {

    /** Any bed, any door, up to eight rooms; a house needs a door and a light. */
    public static final HomeRules DEFAULT = new HomeRules(
            List.of("Bed"),
            List.of("Door"),
            12,
            1500,
            8,
            List.of(
                    new Need("a door", List.of("Door"), 1),
                    new Need("a light", List.of("Torch", "Lantern", "Candle", "Lamp", "Brazier"), 1)));

    /**
     * One thing a house needs.
     *
     * @param name what players read, such as {@code a door}
     * @param blocks words of block ids that count as it, such as {@code Door}; capitals do not matter
     * @param count how many of them the house needs
     */
    public record Need(String name, List<String> blocks, int count) {

        public Need {
            blocks = List.copyOf(blocks);
        }
    }

    /**
     * What a look at a house found.
     *
     * @param cells every block of air of every room, as {@link Home#key}
     * @param blocks how many of each kind of block stand in the rooms or make their walls, by block id
     * @param closed whether the room the look began in is closed
     * @param radius how far the house reaches from where the look began, along any axis
     * @param rooms how many rooms it has
     * @param beds how many beds stand in it
     */
    public record Room(Set<Long> cells, Map<String, Integer> blocks, boolean closed, int radius, int rooms, int beds) {}

    public HomeRules {
        beds = List.copyOf(beds);
        doors = List.copyOf(doors);
        needs = List.copyOf(needs);
    }

    public HomeRules withBeds(List<String> words) {
        return new HomeRules(words, doors, smallest, largest, rooms, needs);
    }

    public boolean isBed(String blockId) {
        return named(blockId, beds);
    }

    public boolean isDoor(String blockId) {
        return named(blockId, doors);
    }

    /**
     * @return whether one of the words is a word of the block's id, the words of an id being what its
     *     underscores part
     */
    public static boolean named(String blockId, List<String> words) {
        if (blockId == null) {
            return false;
        }
        for (String part : blockId.toLowerCase(Locale.ROOT).split("_")) {
            for (String word : words) {
                if (part.equals(word.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * @return what the house lacks, each as a few words for the player; empty for one that is a home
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
                if (named(block.getKey(), need.blocks())) {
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
