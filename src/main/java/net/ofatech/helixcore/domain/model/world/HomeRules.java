package net.ofatech.helixcore.domain.model.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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

    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** The block at a place: null for air, else its id, which may be empty if the game has none. */
    @FunctionalInterface
    public interface Blocks {
        String at(int x, int y, int z);
    }

    /** Follows the air from a bed: the room around it and every closed room behind its doors. */
    public Room walk(int x, int y, int z, Blocks world) {
        Set<Long> house = new HashSet<>();
        Map<String, Integer> blocks = new HashMap<>();
        Set<Long> counted = new HashSet<>();
        // Air beyond a door that turned out to be the open world: not looked at twice.
        Set<Long> open = new HashSet<>();
        ArrayDeque<int[]> starts = new ArrayDeque<>();
        // The bed itself is where the first room is followed from; every other block is a wall or furniture.
        starts.add(new int[] {x, y, z});
        int found = 0;
        int radius = 0;
        boolean first = true;
        while (!starts.isEmpty() && found < this.rooms) {
            int[] start = starts.poll();
            long startKey = Home.key(start[0], start[1], start[2]);
            if (house.contains(startKey) || open.contains(startKey)) {
                continue;
            }
            Set<Long> room = new HashSet<>();
            Map<Long, String> walls = new HashMap<>();
            List<int[]> doors = new ArrayList<>();
            ArrayDeque<int[]> air = new ArrayDeque<>();
            room.add(startKey);
            air.add(start);
            boolean closed = true;
            int reach = 0;
            while (!air.isEmpty() && closed) {
                int[] at = air.poll();
                for (int[] side : SIDES) {
                    int nx = at[0] + side[0];
                    int ny = at[1] + side[1];
                    int nz = at[2] + side[2];
                    long key = Home.key(nx, ny, nz);
                    if (room.contains(key) || house.contains(key)) {
                        continue;
                    }
                    String id = world.at(nx, ny, nz);
                    if (id == null) {
                        if (room.size() >= largest) {
                            closed = false;
                            break;
                        }
                        room.add(key);
                        air.add(new int[] {nx, ny, nz});
                        reach = Math.max(
                                reach, Math.max(Math.abs(nx - x), Math.max(Math.abs(ny - y), Math.abs(nz - z))));
                    } else if (!walls.containsKey(key)) {
                        walls.put(key, id);
                        if (isDoor(id)) {
                            doors.add(new int[] {nx, ny, nz});
                        }
                    }
                }
            }
            if (!closed) {
                if (first) {
                    return new Room(room, blocks, false, 0, 0, 0);
                }
                // Beyond that door is the open world: it is the way out, not another room.
                open.addAll(room);
                continue;
            }
            first = false;
            found++;
            radius = Math.max(radius, reach);
            house.addAll(room);
            walls.forEach((key, id) -> {
                if (!id.isEmpty() && counted.add(key)) {
                    blocks.merge(id, 1, Integer::sum);
                }
            });
            // What lies on the far side of each door is the next room to follow, if it is closed too.
            for (int[] door : doors) {
                for (int[] side : SIDES) {
                    int nx = door[0] + side[0];
                    int ny = door[1] + side[1];
                    int nz = door[2] + side[2];
                    if (!house.contains(Home.key(nx, ny, nz)) && world.at(nx, ny, nz) == null) {
                        starts.add(new int[] {nx, ny, nz});
                    }
                }
            }
        }
        // The bed the look began at stands where the air was followed from, so it is not among the walls.
        int beds = 1;
        for (Map.Entry<String, Integer> block : blocks.entrySet()) {
            if (isBed(block.getKey())) {
                beds += block.getValue();
            }
        }
        return new Room(house, blocks, true, radius, found, beds);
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
