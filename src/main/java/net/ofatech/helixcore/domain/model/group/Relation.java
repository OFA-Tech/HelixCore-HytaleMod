package net.ofatech.helixcore.domain.model.group;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * What two sides are to each other. Two sides have one relationship at a time; having none is being neutral.
 *
 * @param first the side whose id comes first in the alphabet, whichever way round they were given
 * @param second the other side
 * @param kind what they are to each other
 * @param since the second (since 1970) it was made; zero for one made before this was kept
 * @param by the side that declared it; blank for one both agreed to
 * @param fightsFrom the second (since 1970) the fighting starts; zero unless it is a war
 * @param benefits by side, what it is willing to share with the other
 */
public record Relation(
        String first,
        String second,
        Kind kind,
        long since,
        String by,
        long fightsFrom,
        Map<String, Set<Benefit>> benefits) {

    public enum Kind {
        PARTNER,
        ALLY,
        RIVAL,
        WAR
    }

    /** What partners can share. */
    public enum Benefit {
        /** Seeing which members are online. */
        ONLINE,
        /** Hearing each other's shared signals. */
        SIGNALS
    }

    /** One that both sides agreed to, sharing nothing yet. */
    public Relation(String first, String second, Kind kind, long since) {
        this(first, second, kind, since, "", 0, Map.of());
    }

    public Relation {
        Guard.notBlank(first, "first");
        Guard.notBlank(second, "second");
        Guard.notNull(kind, "kind");
        if (first.equals(second)) {
            throw new DomainException("A side has no relationship with itself: " + first);
        }
        if (first.compareTo(second) > 0) {
            String later = first;
            first = second;
            second = later;
        }
        // Gson leaves missing fields null.
        by = by == null ? "" : by;
        Map<String, Set<Benefit>> shared = new HashMap<>();
        if (benefits != null) {
            benefits.forEach((side, ticked) -> shared.put(side, Set.copyOf(ticked)));
        }
        benefits = Map.copyOf(shared);
    }

    /** Tells this relationship from an earlier or later one of the same two sides. */
    public String id() {
        return first + "|" + second + "|" + since;
    }

    public boolean has(String side) {
        return first.equals(side) || second.equals(side);
    }

    /**
     * @param side one of the two sides
     * @return the other one
     */
    public String other(String side) {
        return first.equals(side) ? second : first;
    }
}
