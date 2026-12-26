package net.ofatech.helixcore.application.creature;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.ports.StateStore;

/** Temporary visits; only the time of the last attempt is kept across restarts. */
public final class HunterVisits {

    private static final double CHANCE = 0.1;
    private static final Duration PATIENCE = Duration.ofMinutes(4);

    public record Visit(PlayerId player, UUID body, String world, String role, int level, int highest) {}

    private static final class Active {
        final Visit visit;
        final Instant expires;
        final Set<UUID> attackers = new HashSet<>();
        boolean leaving;

        Active(Visit visit, Instant expires) {
            this.visit = visit;
            this.expires = expires;
        }
    }

    private final StateStore<Long> lastVisit;
    private final Map<PlayerId, Active> players = new HashMap<>();
    private final Map<UUID, Active> bodies = new HashMap<>();

    public HunterVisits(StateStore<Long> lastVisit) {
        this.lastVisit = lastVisit;
    }

    public Optional<Visit> start(
            PlayerId player,
            String world,
            int level,
            int highest,
            int margin,
            int minutes,
            List<String> roles,
            Predicate<String> known,
            boolean reachable,
            boolean sheltered,
            boolean frozen,
            double roll,
            Instant now) {
        if (!reachable || sheltered || frozen || !strong(level, highest, margin) || roll >= CHANCE) {
            return Optional.empty();
        }
        List<String> allowed = roles.stream().filter(known).toList();
        if (allowed.isEmpty()) {
            return Optional.empty();
        }
        var visit = new Visit(
                player, UUID.randomUUID(), world, allowed.get((int) (roll / CHANCE * allowed.size())), level, highest);
        synchronized (this) {
            if (players.containsKey(player)) {
                return Optional.empty();
            }
            var active = new Active(visit, now.plus(PATIENCE));
            players.put(player, active);
            bodies.put(visit.body(), active);
        }
        boolean kept = false;
        try {
            long last = lastVisit.load(player);
            kept = (last == Long.MIN_VALUE
                            || !now.isBefore(Instant.ofEpochMilli(last).plus(Duration.ofMinutes(minutes))))
                    && lastVisit.trySave(player, now.toEpochMilli());
            return kept ? Optional.of(visit) : Optional.empty();
        } finally {
            if (!kept) {
                removed(visit.body());
            }
        }
    }

    public synchronized Optional<Visit> visit(UUID body) {
        return Optional.ofNullable(bodies.get(body)).map(active -> active.visit);
    }

    public synchronized boolean watching(PlayerId player) {
        return players.containsKey(player);
    }

    public boolean rewards(UUID body, IntSupplier level, ToIntFunction<Visit> highest, IntSupplier margin) {
        return visit(body)
                .map(visit -> strong(level.getAsInt(), highest.applyAsInt(visit), margin.getAsInt()))
                .orElse(true);
    }

    public synchronized Optional<UUID> retire(
            PlayerId player, String world, boolean reachable, boolean sheltered, boolean frozen, Instant now) {
        Active active = players.get(player);
        if (active != null
                && (active.leaving
                        || !reachable
                        || sheltered
                        || frozen
                        || !active.visit.world().equals(world)
                        || !now.isBefore(active.expires))) {
            return leave(player);
        }
        return Optional.empty();
    }

    public synchronized Optional<UUID> leave(PlayerId player) {
        Active active = players.get(player);
        if (active == null) {
            return Optional.empty();
        }
        active.leaving = true;
        return Optional.of(active.visit.body());
    }

    public synchronized void removed(UUID body) {
        Active active = bodies.remove(body);
        if (active != null) {
            players.remove(active.visit.player(), active);
        }
    }

    public synchronized void struck(UUID body, UUID attacker) {
        Active active = bodies.get(body);
        if (active != null && !active.leaving) {
            active.attackers.add(attacker);
        }
    }

    public synchronized boolean hunts(UUID body, UUID target) {
        Active active = bodies.get(body);
        return active != null
                && !active.leaving
                && (active.visit.player().value().equals(target) || active.attackers.contains(target));
    }

    public boolean mayStrike(UUID body, UUID target, boolean sheltered, boolean frozen) {
        return !sheltered && !frozen && hunts(body, target);
    }

    public static boolean strong(int level, int highest, int margin) {
        return (long) level - highest >= margin;
    }
}
