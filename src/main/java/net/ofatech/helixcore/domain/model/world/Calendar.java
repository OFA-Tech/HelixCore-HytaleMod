package net.ofatech.helixcore.domain.model.world;

import java.util.List;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * Years and seasons on top of the game's days. A year is its seasons one after the other; day 0 of the world
 * is the first day of the first season of year 1.
 *
 * @param seasons the seasons of a year, in order; none for a server that keeps no calendar
 * @param events dates that set a flag of the server while they last
 */
public record Calendar(List<Season> seasons, List<Event> events) {

    /** No calendar: no season, no year, no dated events. */
    public static final Calendar NONE = new Calendar(List.of(), List.of());

    /**
     * A season.
     *
     * @param name what it is called, such as {@code winter}
     * @param days how many days it lasts
     */
    public record Season(String name, int days) {

        public Season {
            Guard.notBlank(name, "name");
            if (days < 1) {
                throw new DomainException("The season " + name + " lasts at least a day");
            }
        }
    }

    /**
     * A date of every year that sets a flag of the server while it lasts: a festival, a blood moon week, the
     * day the gates open.
     *
     * @param flag the flag that is set from the first day to the last, and cleared after
     * @param from its first day of the year, from 1
     * @param to its last day of the year, from 1; before {@code from} for a date that runs over the new year
     */
    public record Event(String flag, int from, int to) {

        public Event {
            Guard.notBlank(flag, "flag");
            if (from < 1 || to < 1) {
                throw new DomainException("The date of " + flag + " is counted from day 1 of the year");
            }
        }

        /**
         * @param dayOfYear the day of the year, from 1
         * @return whether the date is on
         */
        public boolean on(int dayOfYear) {
            return from <= to ? dayOfYear >= from && dayOfYear <= to : dayOfYear >= from || dayOfYear <= to;
        }
    }

    public Calendar {
        seasons = List.copyOf(seasons);
        events = List.copyOf(events);
    }

    /**
     * @return how many days a year has; 0 with no seasons
     */
    public int yearDays() {
        return seasons.stream().mapToInt(Season::days).sum();
    }

    /**
     * @param day the day of the world, from 0
     * @return the year, from 1; 0 with no seasons
     */
    public long year(long day) {
        return yearDays() == 0 ? 0 : Math.floorDiv(day, (long) yearDays()) + 1;
    }

    /**
     * @param day the day of the world, from 0
     * @return the day of the year, from 1; 0 with no seasons
     */
    public int dayOfYear(long day) {
        return yearDays() == 0 ? 0 : (int) Math.floorMod(day, (long) yearDays()) + 1;
    }

    /**
     * @param day the day of the world, from 0
     * @return the name of the season; empty with no seasons
     */
    public String season(long day) {
        int left = dayOfYear(day);
        for (Season season : seasons) {
            if (left <= season.days()) {
                return season.name();
            }
            left -= season.days();
        }
        return "";
    }
}
