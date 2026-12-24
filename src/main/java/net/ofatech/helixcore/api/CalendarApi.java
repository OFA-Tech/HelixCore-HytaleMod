package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.world.Calendar;

/**
 * The server's calendar: years and seasons a data pack puts on top of the game's days. Every world follows the day
 * of the main world, however long its own days are. Can be asked from any thread and never waits.
 */
public interface CalendarApi {

    /**
     * A day of the calendar.
     *
     * @param year the year, from 1
     * @param dayOfYear the day of the year, from 1
     * @param season the season, named as the pack names it
     */
    record Date(long year, int dayOfYear, String season) {}

    /**
     * @return whether a pack gave this server a calendar with seasons
     */
    boolean kept();

    /**
     * @return the seasons of a year with their days, in order; none with no calendar
     */
    List<Calendar.Season> seasons();

    /**
     * @param worldId the id of a world
     * @return the date there; empty with no calendar, or before the main world has told its day after a start
     */
    Optional<Date> date(UUID worldId);
}
