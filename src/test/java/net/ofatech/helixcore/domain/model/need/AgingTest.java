package net.ofatech.helixcore.domain.model.need;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import org.junit.jupiter.api.Test;

/** What an age gives: each day and each whole year, whole years only. */
class AgingTest {

    private static Aging vampire() {
        return new Aging(
                "vampire",
                "Vampire",
                Optional.empty(),
                true,
                Optional.of(Duration.ofDays(365)),
                List.of(),
                List.of(new Aging.Growth("strength", 0.1, 1, 100), new Aging.Growth("sun", -0.01, -1, -100)));
    }

    @Test
    void aTraitGrowsByTheDayAndByTheWholeYear() {
        // 400 days = one whole year of 365 plus 35 days
        assertThat(vampire().gives(400))
                .containsExactly(
                        new TraitBonus("strength", 41.0), // 0.1 * 400 + 1 * 1
                        new TraitBonus("sun", -5.0)); // -0.01 * 400 + -1 * 1
    }

    @Test
    void wholeYearsOnly() {
        // 364 days is not a whole year of 365 yet
        assertThat(vampire().gives(364))
                .containsExactly(new TraitBonus("strength", 36.4), new TraitBonus("sun", -3.64));
        assertThat(vampire().gives(730))
                .containsExactly(
                        new TraitBonus("strength", 75.0), // 0.1 * 730 + 1 * 2
                        new TraitBonus("sun", -9.3)); // -0.01 * 730 + -1 * 2
    }

    @Test
    void noYearDaysMeansNoYearlyGrowth() {
        Aging noYears = new Aging(
                "no-years",
                "No years",
                Optional.empty(),
                true,
                Optional.empty(),
                List.of(),
                List.of(new Aging.Growth("strength", 0.1, 1, 100)));
        assertThat(noYears.gives(400)).containsExactly(new TraitBonus("strength", 40.0));
    }

    @Test
    void theCapStopsTheGrowth() {
        Aging capped = new Aging(
                "capped",
                "Capped",
                Optional.empty(),
                true,
                Optional.of(Duration.ofDays(365)),
                List.of(),
                List.of(new Aging.Growth("strength", 0.1, 1, 5)));
        // 1000 days = two whole years, but the cap stops the bonus at 5
        assertThat(capped.gives(1000)).containsExactly(new TraitBonus("strength", 5.0));
    }
}
