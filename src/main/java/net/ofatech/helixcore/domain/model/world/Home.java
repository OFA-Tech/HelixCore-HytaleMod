package net.ofatech.helixcore.domain.model.world;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * A place that belongs to a player: a cube of the world around where they claimed it, with a list of who has
 * been invited in. Powers react to it: a creature that needs an invitation cannot cross its threshold.
 *
 * @param owner whose it is
 * @param world the game world it is in
 * @param x its centre
 * @param y its centre
 * @param z its centre
 * @param radius how far it reaches from its centre along each axis, in blocks
 * @param guests who has been invited in
 */
public record Home(UUID owner, String world, double x, double y, double z, int radius, Set<UUID> guests) {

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
    }

    public boolean holds(Spot spot) {
        return spot.world().equals(world)
                && Math.abs(spot.x() - x) <= radius
                && Math.abs(spot.y() - y) <= radius
                && Math.abs(spot.z() - z) <= radius;
    }

    public boolean overlaps(Home other) {
        return other.world().equals(world)
                && Math.abs(other.x() - x) <= radius + other.radius()
                && Math.abs(other.y() - y) <= radius + other.radius()
                && Math.abs(other.z() - z) <= radius + other.radius();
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
        return new Home(owner, world, x, y, z, radius, next);
    }

    /**
     * @return the nearest spot just outside this home for someone standing inside it, level with them
     */
    public Spot outside(Spot inside) {
        double alongX = radius - Math.abs(inside.x() - x);
        double alongZ = radius - Math.abs(inside.z() - z);
        if (alongX <= alongZ) {
            return new Spot(world, x + (inside.x() >= x ? radius + 1.5 : -radius - 1.5), inside.y(), inside.z());
        }
        return new Spot(world, inside.x(), inside.y(), z + (inside.z() >= z ? radius + 1.5 : -radius - 1.5));
    }
}
