package net.ofatech.helixcore.application.summon;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.summon.Summon;

/**
 * What single creatures have been told, by the body that is out. A creature that is sent away, or called again,
 * has a new body and no order.
 */
public final class Stances {

    public record Point(double x, double y, double z) {

        double to(Point other) {
            return Math.sqrt(Math.pow(x - other.x, 2) + Math.pow(y - other.y, 2) + Math.pow(z - other.z, 2));
        }
    }

    /**
     * What to do with a creature now.
     *
     * @param leash where its own nature is to keep it about; null to leave that alone
     * @param teleport where to put it at once; null to leave it where it is
     */
    public record Move(Point leash, Point teleport) {}

    public record Ordered(UUID body, PlayerId owner, Summon.Stance stance) {}

    private record Held(PlayerId owner, Summon.Stance stance, String world, Point spot) {}

    // How far a follower may trail its owner, and a staying creature its spot.
    private static final double FOLLOWS = 12;
    private static final double STAYS = 2;

    private record Leash(String world, Point at) {}

    private final Map<UUID, Held> held = new ConcurrentHashMap<>();
    // shortcut: kept in memory, so a restart during an order leaves the creature leashed where the order put it.
    private final Map<UUID, Leash> leashes = new ConcurrentHashMap<>();

    /** The order after this one, for a button that steps through those the creature can take. */
    public static Summon.Stance next(Summon.Stance stance, boolean adopted) {
        Summon.Stance next = Summon.Stance.values()[(stance.ordinal() + 1) % Summon.Stance.values().length];
        return adopted && next == Summon.Stance.PROTECT ? next(next, true) : next;
    }

    /** Whether it was told to keep to a spot, so it is not brought back for straying. */
    public boolean keepsAway(UUID body) {
        Summon.Stance stance = of(body);
        return stance == Summon.Stance.STAY || stance == Summon.Stance.WANDER;
    }

    public void set(UUID body, PlayerId owner, Summon.Stance stance) {
        if (stance == Summon.Stance.NONE) {
            held.remove(body);
        } else {
            held.put(body, new Held(owner, stance, null, null));
        }
    }

    public Summon.Stance of(UUID body) {
        Held one = held.get(body);
        return one == null ? Summon.Stance.NONE : one.stance();
    }

    public List<Ordered> ordered() {
        return held.entrySet().stream()
                .map(one -> new Ordered(
                        one.getKey(), one.getValue().owner(), one.getValue().stance()))
                .toList();
    }

    /** Remembers where the creature was leashed before the first order touched it. */
    public void keep(UUID body, String world, Point leash) {
        leashes.putIfAbsent(body, new Leash(world, leash));
    }

    /** Bodies whose order is over and that are still to get their old leash back. */
    public Set<UUID> ended() {
        return leashes.keySet().stream().filter(body -> !held.containsKey(body)).collect(Collectors.toSet());
    }

    public Optional<Point> giveBack(UUID body, String world) {
        if (held.containsKey(body)) {
            return Optional.empty();
        }
        Leash old = leashes.remove(body);
        return old != null && old.world().equals(world) ? Optional.of(old.at()) : Optional.empty();
    }

    /** The order is over: the creature was let go or changed hands. */
    public void end(UUID body) {
        held.remove(body);
    }

    /** The body itself is gone, so there is nothing to give back. */
    public void gone(UUID body) {
        held.remove(body);
        leashes.remove(body);
    }

    /** Whether it goes after what its owner hits. */
    public boolean joins(UUID body) {
        Summon.Stance stance = of(body);
        return stance == Summon.Stance.NONE || stance == Summon.Stance.FOLLOW;
    }

    /** Whether it goes after whoever hits its owner. */
    public boolean defends(UUID body) {
        return joins(body) || of(body) == Summon.Stance.PROTECT;
    }

    /** It was brought to its owner, so it no longer stays or wanders where it was. */
    public void recalled(UUID body) {
        if (keepsAway(body)) {
            held.remove(body);
        }
    }

    /**
     * @param at where the creature is, in {@code world}
     * @param owner where its owner is; null when they are not in that world
     */
    public Move step(UUID body, String world, Point at, Point owner) {
        Held one = held.computeIfPresent(
                body, (id, now) -> world.equals(now.world()) ? now : new Held(now.owner(), now.stance(), world, at));
        if (one == null) {
            return new Move(null, null);
        }
        return switch (one.stance()) {
            case FOLLOW, PROTECT -> new Move(owner, owner != null && at.to(owner) > FOLLOWS ? owner : null);
            case STAY -> new Move(one.spot(), at.to(one.spot()) > STAYS ? one.spot() : null);
            case WANDER -> new Move(one.spot(), null);
            case NONE -> new Move(null, null);
        };
    }
}
