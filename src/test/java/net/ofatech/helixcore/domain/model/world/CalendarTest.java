package net.ofatech.helixcore.domain.model.world;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Years, seasons and dates counted from the days of the world. */
class CalendarTest {

    private final Calendar calendar = new Calendar(
            List.of(new Calendar.Season("spring", 3), new Calendar.Season("winter", 2)),
            List.of(new Calendar.Event("festival", 2, 3), new Calendar.Event("long-night", 5, 1)));

    @Test
    void aDayIsAYearADayOfItAndASeason() {
        assertThat(calendar.yearDays()).isEqualTo(5);
        assertThat(calendar.year(0)).isEqualTo(1);
        assertThat(calendar.dayOfYear(0)).isEqualTo(1);
        assertThat(calendar.season(2)).isEqualTo("spring");
        assertThat(calendar.season(3)).isEqualTo("winter");
        assertThat(calendar.year(5)).isEqualTo(2);
        assertThat(calendar.dayOfYear(7)).isEqualTo(3);
    }

    @Test
    void aDateHoldsFromItsFirstDayToItsLastAndCanRunOverTheNewYear() {
        Calendar.Event festival = calendar.events().get(0);
        assertThat(festival.on(1)).isFalse();
        assertThat(festival.on(2)).isTrue();
        assertThat(festival.on(3)).isTrue();
        assertThat(festival.on(4)).isFalse();

        Calendar.Event night = calendar.events().get(1);
        assertThat(night.on(5)).isTrue();
        assertThat(night.on(1)).isTrue();
        assertThat(night.on(3)).isFalse();
    }

    @Test
    void aServerWithNoCalendarHasNoSeason() {
        assertThat(Calendar.NONE.season(12)).isEmpty();
        assertThat(Calendar.NONE.year(12)).isZero();
    }
}
