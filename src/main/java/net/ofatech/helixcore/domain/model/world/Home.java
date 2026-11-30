package net.ofatech.helixcore.domain.model.world;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * A room that belongs to a player: the closed space around the home block they placed, with a list of who has
 * been invited in. Powers react to it: a creature that needs an invitation cannot cross its threshold.
 *
 * @param owner whose it is
 * @param world the game world it is in
 * @param x the block its home block stands in
 * @param y the block its home block stands in
 * @param z the block its home block stands in
 * @param radius how far the room reaches from its home block along any axis, in blocks
 * @param guests who has been invited in
 * @param cells every block of air the room is made of, as {@link #key}
 * @param resident the id of the townsperson who moved in, or empty
 * @param residentEntity the entity of that townsperson in the world, or empty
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
        String resident,
        String residentEntity) {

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
        resident = resident == null ? "" : resident;
        residentEntity = residentEntity == null ? "" : residentEntity;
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
     * @return whether someone standing there stands in this room; the doorway itself is outside
     */
    public boolean holds(Spot spot) {
        return spot.world().equals(world)
                && cells.contains(
                        key((int) Math.floor(spot.x()), (int) Math.floor(spot.y()), (int) Math.floor(spot.z())));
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
        return new Home(owner, world, x, y, z, radius, next, cells, resident, residentEntity);
    }

    public Home withResident(String id, String entity) {
        return new Home(owner, world, x, y, z, radius, guests, cells, id, entity);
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
