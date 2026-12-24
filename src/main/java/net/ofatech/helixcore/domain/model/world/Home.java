package net.ofatech.helixcore.domain.model.world;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A house that belongs to a player: the closed room around a bed they placed, and every closed room joined to
 * it by a door, with a list of who has been invited in. Powers react to it: a creature that needs an invitation
 * cannot cross its threshold.
 *
 * @param owner whose it is
 * @param world the game world it is in
 * @param x the block the bed that made it stands in
 * @param y the block the bed that made it stands in
 * @param z the block the bed that made it stands in
 * @param radius how far the house reaches from that bed along any axis, in blocks
 * @param guests who has been invited in
 * @param cells every block of air the house is made of, as {@link #key}
 * @param rooms how many rooms it has
 * @param beds how many beds stand in it; each one past the owner's own is a place for a townsperson
 * @param residents the townspeople who moved in: their entity in the world, by resident id
 */
public record Home(
        UUID owner,
        String world,
        int x,
        int y,
        int z,
        int radius,
        Set<UUID> guests,
        Set<Long> cells,
        int rooms,
        int beds,
        Map<String, String> residents) {

    /** Where someone stands. */
    public record Spot(String world, double x, double y, double z) {}

    /** What a home is to someone standing in it. */
    public enum Standing {
        /** They stand in no home. */
        OUTSIDE,
        OWN,
        GUEST,
        /** They stand in the home of someone who has not invited them. */
        UNINVITED
    }

    public Home {
        // Gson leaves a missing field null.
        guests = guests == null ? Set.of() : Set.copyOf(guests);
        cells = cells == null ? Set.of() : Set.copyOf(cells);
        residents = residents == null ? Map.of() : Map.copyOf(residents);
    }

    /**
     * @return one number for a block of the world, to keep a room's blocks in a set
     */
    public static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    /**
     * @return what names this home: the world and the block its home block stands in
     */
    public String id() {
        return id(world, x, y, z);
    }

    public static String id(String world, int x, int y, int z) {
        return world + "|" + x + "|" + y + "|" + z;
    }

    /**
     * @return whether someone standing there stands in this house; its doorways are not part of it
     */
    public boolean holds(Spot spot) {
        return spot.world().equals(world)
                && cells.contains(
                        key((int) Math.floor(spot.x()), (int) Math.floor(spot.y()), (int) Math.floor(spot.z())));
    }

    /**
     * @return whether that spot is in this house or at most so many blocks from the space it reaches
     */
    public boolean near(Spot spot, double blocks) {
        double reach = radius + blocks;
        return spot.world().equals(world)
                && Math.abs(spot.x() - x) <= reach
                && Math.abs(spot.y() - y) <= reach
                && Math.abs(spot.z() - z) <= reach;
    }

    public boolean overlaps(Home other) {
        return other.world().equals(world) && other.cells().stream().anyMatch(cells::contains);
    }

    public Standing standing(UUID who) {
        return who.equals(owner) ? Standing.OWN : guests.contains(who) ? Standing.GUEST : Standing.UNINVITED;
    }

    public Home withGuest(UUID guest, boolean invited) {
        Set<UUID> next = new HashSet<>(guests);
        if (invited) {
            next.add(guest);
        } else {
            next.remove(guest);
        }
        return new Home(owner, world, x, y, z, radius, next, cells, rooms, beds, residents);
    }

    /**
     * @return how many townspeople it has beds for: every bed but the owner's own
     */
    public int places() {
        return Math.max(0, beds - 1);
    }

    /**
     * @param entity the townsperson's entity in the world, or empty to move them out
     */
    public Home withResident(String id, String entity) {
        Map<String, String> next = new HashMap<>(residents);
        if (entity.isEmpty()) {
            next.remove(id);
        } else {
            next.put(id, entity);
        }
        return new Home(owner, world, x, y, z, radius, guests, cells, rooms, beds, next);
    }

    /**
     * @return this house as a new look at its rooms found it, with its guests and townspeople kept
     */
    public Home rebuilt(HomeRules.Room look) {
        return new Home(
                owner, world, x, y, z, look.radius(), guests, look.cells(), look.rooms(), look.beds(), residents);
    }

    /**
     * @return a spot beyond the room's farthest wall for someone standing inside it, level with them, on the
     *     side they are nearest
     */
    public Spot outside(Spot inside) {
        double fromX = inside.x() - (x + 0.5);
        double fromZ = inside.z() - (z + 0.5);
        if (Math.abs(fromX) >= Math.abs(fromZ)) {
            return new Spot(world, x + 0.5 + (fromX >= 0 ? radius + 2.5 : -radius - 2.5), inside.y(), inside.z());
        }
        return new Spot(world, inside.x(), inside.y(), z + 0.5 + (fromZ >= 0 ? radius + 2.5 : -radius - 2.5));
    }
}
