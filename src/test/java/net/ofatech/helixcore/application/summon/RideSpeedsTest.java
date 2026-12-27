package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RideSpeedsTest {

    private static final long SECOND = 1_000_000_000L;
    private static final UUID HORSE = UUID.randomUUID();
    private static final UUID ANA = UUID.randomUUID();

    private final List<String> logged = new ArrayList<>();
    private final RideSpeeds rides = new RideSpeeds(logged::add);
    private long now;

    private void at(double x, double z) {
        at(ANA, "orbis", 0, x, z);
    }

    private void at(UUID rider, String world, long teleport, double x, double z) {
        now += SECOND;
        rides.seen(HORSE, rider, "Tamed_Horse", world, teleport, x, z, now);
    }

    private void over() {
        now += 10 * SECOND;
        rides.sweep(now);
    }

    @Test
    void aRideThatEndedIsLoggedOnceWithItsKindLengthAndFastestSidewaysSpeed() {
        at(0, 0);
        at(100, 0);
        at(103, 4);
        at(111, 10);
        at(112, 10);
        at(113, 10);
        rides.sweep(now + SECOND);
        assertThat(logged).isEmpty();

        over();
        over();

        assertThat(logged).containsExactly("Ride ended: Tamed_Horse, 4 s, fastest 10.0 blocks a second sideways");
    }

    @Test
    void fewerThanThreeMeasuredSecondsLogNothing() {
        at(0, 0);
        at(1, 0);
        at(2, 0);
        at(3, 0);
        over();

        assertThat(logged).isEmpty();
    }

    @Test
    void teleportsAndWorldChangesAreNotCountedAsSpeed() {
        at(0, 0);
        at(0, 0);
        at(2, 0);
        at(ANA, "orbis", 7, 500, 0);
        at(ANA, "orbis", 7, 502, 0);
        at(ANA, "instance", 7, 900, 0);
        at(ANA, "instance", 7, 902, 0);
        over();

        assertThat(logged).singleElement().asString().contains("3 s", "fastest 2.0 ");
    }

    @Test
    void anotherRiderStartsAnotherRide() {
        for (int step = 0; step < 5; step++) {
            at(step, 0);
        }
        UUID bo = UUID.randomUUID();
        for (int step = 0; step < 5; step++) {
            at(bo, "orbis", 0, 100 + step * 3, 0);
        }
        over();

        assertThat(logged).hasSize(2);
        assertThat(logged.getFirst()).contains("fastest 1.0 ");
        assertThat(logged.getLast()).contains("fastest 3.0 ");
    }

    @Test
    void twoLooksCloseTogetherAreMeasuredAsOne() {
        at(0, 0);
        at(1, 0);
        at(2, 0);
        rides.seen(HORSE, ANA, "Tamed_Horse", "orbis", 0, 4, 0, now + SECOND / 10);
        at(3, 0);
        at(4, 0);
        over();

        assertThat(logged).singleElement().asString().contains("fastest 1.0 ");
    }
}
