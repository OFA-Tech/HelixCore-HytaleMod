package net.ofatech.helixcore.application.world;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.TreeMap;
import java.util.UUID;
import net.ofatech.helixcore.api.CalendarApi;
import net.ofatech.helixcore.domain.model.world.Calendar;

/** Keeps the server's calendar and the day of the main world, which every world's date follows. */
public final class CalendarService implements CalendarApi {

    private volatile Calendar calendar = Calendar.NONE;
    private volatile OptionalLong day = OptionalLong.empty();

    /** The calendar a pack gives; the last one is used. */
    public void use(Calendar next) {
        calendar = next;
    }

    /**
     * @param day the day of the main world, from 0
     */
    public void today(long day) {
        this.day = OptionalLong.of(day);
    }

    /**
     * @param other asked only when this server keeps no calendar
     * @return the season in this world; empty where there is none
     */
    public String season(java.util.UUID world, java.util.function.Supplier<String> other) {
        return kept()
                ? date(world)
                        .map(net.ofatech.helixcore.api.CalendarApi.Date::season)
                        .orElse("")
                : other.get();
    }

    @Override
    public boolean kept() {
        return calendar.yearDays() > 0;
    }

    @Override
    public List<Calendar.Season> seasons() {
        return calendar.seasons();
    }

    @Override
    public Optional<Date> date(UUID worldId) {
        Calendar now = calendar;
        OptionalLong today = day;
        return now.yearDays() == 0 || today.isEmpty()
                ? Optional.empty()
                : Optional.of(new Date(
                        now.year(today.getAsLong()), now.dayOfYear(today.getAsLong()), now.season(today.getAsLong())));
    }

    /**
     * @return for each flag a date of the calendar sets, whether it is set today; none before the day is known
     */
    public Map<String, Boolean> flags() {
        Calendar now = calendar;
        OptionalLong today = day;
        Map<String, Boolean> on = new TreeMap<>();
        if (now.yearDays() > 0 && today.isPresent()) {
            int dayOfYear = now.dayOfYear(today.getAsLong());
            // One answer for each flag: two dates may share one, and it is set while either is on.
            now.events().forEach(event -> on.merge(event.flag(), event.on(dayOfYear), Boolean::logicalOr));
        }
        return on;
    }
}
