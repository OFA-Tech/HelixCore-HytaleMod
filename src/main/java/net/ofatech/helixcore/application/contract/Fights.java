package net.ofatech.helixcore.application.contract;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Remembers who struck first in each fight between two players. Times are seconds since 1970. */
final class Fights {

    /** A fight is over after this many seconds without a hit between the two. */
    static final long OVER_AFTER = 30;

    private record Fight(UUID startedBy, long lastHit) {

        boolean over(long now) {
            return now - lastHit >= OVER_AFTER;
        }
    }

    private final Map<Set<UUID>, Fight> fights = new HashMap<>();

    /** Notes a hit of one player on another; hitting oneself is no fight. */
    synchronized void struck(UUID by, UUID hurt, long now) {
        if (!by.equals(hurt)) {
            fights.compute(
                    Set.of(by, hurt),
                    (both, fight) -> new Fight(fight == null || fight.over(now) ? by : fight.startedBy(), now));
        }
    }

    /** Who started the fight the two are in at that second; empty if they are in none. */
    synchronized Optional<UUID> startedBy(UUID one, UUID other, long now) {
        return one.equals(other)
                ? Optional.empty()
                : Optional.ofNullable(fights.get(Set.of(one, other)))
                        .filter(fight -> !fight.over(now))
                        .map(Fight::startedBy);
    }

    /** Forgets the fights that are over. */
    synchronized void tidy(long now) {
        fights.values().removeIf(fight -> fight.over(now));
    }
}
