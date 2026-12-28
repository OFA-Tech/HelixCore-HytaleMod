package net.ofatech.helixcore.domain.model.progress;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.action.Action;

/**
 * Makes a quest repeat. A daily, weekly or {@link Kind#EVERY} quest comes to every player by itself and starts
 * over; a player who joined a period, left it unfinished and came back in the next pays the penalty. A repeatable
 * quest is started by the player, and can be started again a while after it was claimed.
 *
 * @param questId the quest that repeats
 * @param period for {@code EVERY}, how long each player has, counted from when they got it; for a repeatable quest,
 *     the wait after a claim, which may be zero; one day or one week for the others
 * @param penalty what happens to a player who had not finished it in time; a repeatable quest has none
 * @param kind how it repeats
 */
public record Routine(String questId, Duration period, List<Action> penalty, Kind kind) {

    /** How a quest repeats. */
    public enum Kind {
        EVERY,
        DAILY,
        WEEKLY,
        REPEATABLE
    }

    /**
     * When the server's days and weeks start over; weeks do on Monday.
     *
     * @param zone the time zone the hour is read in
     * @param hour the hour of the day, 0 to 23
     */
    public record Reset(ZoneId zone, int hour) {

        public static final Reset UTC_MIDNIGHT = new Reset(ZoneOffset.UTC, 0);

        /** As an admin typed it: what is not a zone or an hour is read as UTC and midnight. */
        public static Reset of(String zone, int hour) {
            ZoneId known = ZoneOffset.UTC;
            try {
                known = ZoneId.of(zone.trim());
            } catch (DateTimeException ignored) {
                // Stays UTC.
            }
            return new Reset(known, hour < 0 || hour > 23 ? 0 : hour);
        }

        /**
         * @param periods 0 for the latest reset, 1 for the one before it
         * @return when that daily or weekly reset was, in seconds since 1970
         */
        public long at(Kind kind, Instant now, int periods) {
            LocalDate day = now.atZone(zone).toLocalDate();
            int days = kind == Kind.WEEKLY ? 7 : 1;
            if (kind == Kind.WEEKLY) {
                day = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            }
            if (ZonedDateTime.of(day, LocalTime.of(hour, 0), zone).toInstant().isAfter(now)) {
                day = day.minusDays(days);
            }
            return ZonedDateTime.of(day.minusDays((long) days * periods), LocalTime.of(hour, 0), zone)
                    .toEpochSecond();
        }
    }

    /**
     * What is saved about one player's routines.
     *
     * @param started when each repeating quest last started over for them, or for a repeatable one was last
     *     claimed, in seconds since 1970, by quest id
     */
    public record State(Map<String, Long> started) {

        public static final State EMPTY = new State(Map.of());

        public State {
            // Gson leaves a missing field null.
            started = started == null ? Map.of() : Map.copyOf(started);
        }

        public State with(String questId, long second) {
            Map<String, Long> next = new HashMap<>(started);
            next.put(questId, second);
            return new State(next);
        }
    }

    public Routine {
        Guard.notBlank(questId, "questId");
        Guard.notNull(period, "period");
        Guard.notNull(kind, "kind");
        penalty = List.copyOf(Guard.notNull(penalty, "penalty"));
        if (period.isNegative() || period.isZero() && kind != Kind.REPEATABLE) {
            throw new DomainException("The routine of " + questId + " needs a period above zero");
        }
        if (kind == Kind.REPEATABLE && !penalty.isEmpty()) {
            throw new DomainException("The repeatable quest " + questId + " cannot have a penalty");
        }
    }

    /** A quest that starts over every {@code period}, counted for each player. */
    public Routine(String questId, Duration period, List<Action> penalty) {
        this(questId, period, penalty, Kind.EVERY);
    }

    /** Starts over at the server's daily reset. */
    public static Routine daily(String questId, List<Action> penalty) {
        return new Routine(questId, Duration.ofDays(1), penalty, Kind.DAILY);
    }

    /** Starts over at the server's weekly reset. */
    public static Routine weekly(String questId, List<Action> penalty) {
        return new Routine(questId, Duration.ofDays(7), penalty, Kind.WEEKLY);
    }

    /** Started by the player, and again once {@code wait} has passed since the claim. */
    public static Routine repeatable(String questId, Duration wait) {
        return new Routine(questId, wait, List.of(), Kind.REPEATABLE);
    }
}
