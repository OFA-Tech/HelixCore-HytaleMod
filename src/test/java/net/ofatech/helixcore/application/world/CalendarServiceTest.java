package net.ofatech.helixcore.application.world;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.helixcore.api.CalendarApi.Date;
import net.ofatech.helixcore.domain.model.world.Calendar;
import org.junit.jupiter.api.Test;

/** The date other mods and conditions are told: one for the server, by the main world's day. */
class CalendarServiceTest {

    private static final UUID MAIN = new UUID(0, 1);
    private static final UUID MOON = new UUID(0, 2);

    private final CalendarService service = new CalendarService();
    private final Calendar calendar = new Calendar(
            List.of(new Calendar.Season("Spring", 3), new Calendar.Season("Winter", 2)),
            List.of(
                    new Calendar.Event("festival", 1, 1),
                    new Calendar.Event("festival", 4, 4),
                    new Calendar.Event("long-night", 5, 5)));

    @Test
    void everyWorldHasTheDateOfTheMainWorldsDay() {
        service.use(calendar);
        service.today(8);

        assertThat(service.kept()).isTrue();
        assertThat(service.seasons()).isEqualTo(calendar.seasons());
        assertThat(service.date(MAIN)).contains(new Date(2, 4, "Winter"));
        assertThat(service.date(MOON)).isEqualTo(service.date(MAIN));
    }

    @Test
    void theFirstDayIsADateButAnUnknownDayIsNot() {
        service.use(calendar);
        assertThat(service.date(MAIN)).isEmpty();
        assertThat(service.flags())
                .as("no flag is cleared before the day is known")
                .isEmpty();

        service.today(0);
        assertThat(service.date(MAIN)).contains(new Date(1, 1, "Spring"));
    }

    @Test
    void aFlagTwoDatesShareIsSetWhileEitherIsOn() {
        service.use(calendar);
        service.today(3);
        assertThat(service.flags()).isEqualTo(Map.of("festival", true, "long-night", false));
        service.today(4);
        assertThat(service.flags()).isEqualTo(Map.of("festival", false, "long-night", true));
    }

    @Test
    void aServerWithNoCalendarHasNoDate() {
        service.today(8);
        assertThat(service.kept()).isFalse();
        assertThat(service.seasons()).isEmpty();
        assertThat(service.date(MAIN)).isEmpty();
        assertThat(service.flags()).isEmpty();
    }

    @Test
    void anotherModsSeasonCountsOnlyWhereThisServerKeepsNoCalendar() {
        var calendar = new CalendarService();
        var world = java.util.UUID.randomUUID();
        assertThat(calendar.season(world, () -> "theirs")).isEqualTo("theirs");

        calendar.use(new net.ofatech.helixcore.domain.model.world.Calendar(
                java.util.List.of(new net.ofatech.helixcore.domain.model.world.Calendar.Season("ours", 10)),
                java.util.List.of()));

        assertThat(calendar.season(world, () -> "theirs"))
                .as("before the day is known")
                .isEmpty();
    }
}
