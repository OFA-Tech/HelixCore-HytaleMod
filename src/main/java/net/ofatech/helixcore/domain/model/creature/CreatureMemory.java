package net.ofatech.helixcore.domain.model.creature;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * What one creature remembers about players. Both values fade with real time, worked out when they are read, so a
 * creature that is not loaded needs no timer.
 *
 * @param rows what it remembers, by player
 */
public record CreatureMemory(Map<UUID, Row> rows) {

    /** What a memory may say of a player: nothing about a creature's own summoner, who shares its spawn lineage. */
    public static View toward(View seen, String creatureLineage, String playerLineage) {
        return creatureLineage != null && creatureLineage.equals(playerLineage) ? View.NONE : seen;
    }

    public static final CreatureMemory EMPTY = new CreatureMemory(Map.of());

    /** Under this, for both values, a row is too faint to keep. */
    private static final double FAINT = 0.05;

    /** A faint row is kept this long after its last change, so small steps can add up. */
    private static final Duration FAINT_KEPT = Duration.ofDays(1);

    /** What a creature's memory makes of a player. */
    public enum View {
        HOSTILE,
        FRIENDLY,
        /** No answer: the game decides as it would without a memory. */
        NONE
    }

    /**
     * What a creature remembers about one player.
     *
     * @param familiarity how well it knows the player, 0 to 1
     * @param regard what it thinks of the player, -1 to 1; below zero is a grudge
     * @param last when the row last changed
     */
    public record Row(double familiarity, double regard, Instant last) {

        public Row {
            Guard.notNull(last, "last");
            if (!Double.isFinite(familiarity) || !Double.isFinite(regard)) {
                throw new DomainException("A creature's memory needs finite numbers");
            }
            familiarity = Math.clamp(familiarity, 0, 1);
            regard = Math.clamp(regard, -1, 1);
        }
    }

    /** A change in what a creature remembers about a player, and what it made of them before and after. */
    public record Change(PlayerId creature, PlayerId player, Row row, View before, View after) {}

    /**
     * What events teach a creature about a player.
     *
     * @param hurtFamiliarity added to familiarity when the player hurts it
     * @param hurtRegard the least regard lost when the player hurts it; a bigger hit costs the part of its health lost
     * @param killFamiliarity added to familiarity when the player kills one of its kind
     * @param killRegard the regard lost when the player kills one of its kind
     * @param killRadius how near it must be to such a kill, in blocks
     * @param nearFamiliarity added to familiarity for each minute the player stays near without a fight
     * @param nearRadius how near that is, in blocks
     */
    public record Learning(
            double hurtFamiliarity,
            double hurtRegard,
            double killFamiliarity,
            double killRegard,
            double killRadius,
            double nearFamiliarity,
            double nearRadius) {

        public static final Learning DEFAULT = new Learning(0.1, 0.05, 0.1, 0.4, 16, 0.02, 12);

        public Learning {
            for (double number : new double[] {
                hurtFamiliarity, hurtRegard, killFamiliarity, killRegard, killRadius, nearFamiliarity, nearRadius
            }) {
                if (!(number >= 0) || Double.isInfinite(number)) {
                    throw new DomainException("What a creature learns needs numbers of zero or more");
                }
            }
        }
    }

    /**
     * How a kind of creature remembers.
     *
     * @param players how many players one creature remembers
     * @param friendly whether a high regard makes it friendly
     * @param regardHalf how long until regard is half of what it was
     * @param familiarityHalf how long until familiarity is half of what it was
     * @param hostileAt the regard at which, and below which, it is hostile
     * @param friendlyAt the regard at which, and above which, it is friendly, if it may be
     * @param learning what events teach it
     */
    public record Rules(
            int players,
            boolean friendly,
            Duration regardHalf,
            Duration familiarityHalf,
            double hostileAt,
            double friendlyAt,
            Learning learning) {

        public static final Rules DEFAULT =
                new Rules(16, false, Duration.ofDays(3), Duration.ofDays(7), -0.3, 0.5, Learning.DEFAULT);

        public Rules {
            Guard.notNull(learning, "learning");
            if (players < 1) {
                throw new DomainException("A creature with a memory must remember at least one player");
            }
            if (!Guard.notNull(regardHalf, "regardHalf").isPositive()
                    || !Guard.notNull(familiarityHalf, "familiarityHalf").isPositive()) {
                throw new DomainException("The time a creature's memory takes to fade must be above zero");
            }
            if (!(hostileAt < 0 && friendlyAt > 0)) {
                throw new DomainException("A creature must be hostile below zero regard and friendly above it");
            }
        }
    }

    public CreatureMemory {
        rows = Map.copyOf(Guard.notNull(rows, "rows"));
    }

    /**
     * @return what it remembers about the player now, already faded; both values are 0 for a stranger
     */
    public Row of(UUID player, Instant now, Rules rules) {
        Row row = rows.get(player);
        return row == null
                ? new Row(0, 0, now)
                : new Row(
                        row.familiarity() * left(row.last(), now, rules.familiarityHalf()),
                        row.regard() * left(row.last(), now, rules.regardHalf()),
                        row.last());
    }

    /**
     * @param familiarity how much to add; may be below zero
     * @param regard how much to add; may be below zero
     * @return the memory after the change; when it is full, the least familiar other player is forgotten
     */
    public CreatureMemory change(UUID player, double familiarity, double regard, Instant now, Rules rules) {
        Row before = of(player, now, rules);
        Map<UUID, Row> next = new HashMap<>(pruned(now, rules).rows);
        next.remove(player);
        while (next.size() >= rules.players()) {
            next.remove(Collections.min(
                    next.keySet(),
                    Comparator.comparingDouble(
                            (UUID other) -> of(other, now, rules).familiarity())));
        }
        next.put(player, new Row(before.familiarity() + familiarity, before.regard() + regard, now));
        return new CreatureMemory(next);
    }

    /**
     * @return the memory without the rows that have faded away
     */
    public CreatureMemory pruned(Instant now, Rules rules) {
        Map<UUID, Row> kept = new HashMap<>(rows);
        kept.entrySet().removeIf(entry -> {
            Row row = of(entry.getKey(), now, rules);
            return row.familiarity() < FAINT
                    && Math.abs(row.regard()) < FAINT
                    && !now.isBefore(row.last().plus(FAINT_KEPT));
        });
        return new CreatureMemory(kept);
    }

    /**
     * @param forgotten players to forget, each with when; what was learnt after that stays
     * @return the memory without them
     */
    public CreatureMemory forgetting(Map<UUID, Instant> forgotten) {
        Map<UUID, Row> kept = new HashMap<>(rows);
        kept.entrySet().removeIf(entry -> {
            Instant at = forgotten.get(entry.getKey());
            return at != null && !entry.getValue().last().isAfter(at);
        });
        return new CreatureMemory(kept);
    }

    public View view(UUID player, Instant now, Rules rules) {
        double regard = of(player, now, rules).regard();
        if (regard <= rules.hostileAt()) {
            return View.HOSTILE;
        }
        return rules.friendly() && regard >= rules.friendlyAt() ? View.FRIENDLY : View.NONE;
    }

    /** The part left of a value after fading; all of it when the clock was set back. */
    private static double left(Instant last, Instant now, Duration half) {
        double passed = Math.max(0, Duration.between(last, now).toMillis());
        return Math.pow(0.5, passed / half.toMillis());
    }
}
