package net.ofatech.helixcore.application.duel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.progress.TravelService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** A duel nobody dies of, and a journey to a place found. */
class DuelServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));

    private Instant now = Instant.parse("2026-11-30T12:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    };
    private final List<String> signals = new ArrayList<>();

    @Test
    void aDuelIsAgreedSoftensOnlyTheBlowThatWouldKillAndNamesAWinner() {
        DuelService duels = new DuelService(
                (player, signal) -> signals.add(player.value().toString().substring(35) + " " + signal),
                (player, body) -> {},
                clock);

        assertThat(duels.challenge(ANA, ANA).error().code()).isEqualTo("Duels.Self");
        assertThat(duels.accept(BO).error().code()).isEqualTo("Duels.NoChallenge");
        assertThat(duels.challenge(ANA, BO).isSuccess()).isTrue();
        assertThat(duels.onHit(BO, ANA, 50, 20))
                .as("not agreed yet: a blow is a blow")
                .isEqualTo(50);
        assertThat(duels.accept(BO).value()).isEqualTo(ANA);
        assertThat(duels.opponent(ANA)).contains(BO);
        assertThat(duels.challenge(CY, ANA).error().code()).isEqualTo("Duels.Busy");

        assertThat(duels.onHit(BO, ANA, 5, 20))
                .as("an ordinary blow lands whole")
                .isEqualTo(5);
        assertThat(duels.onHit(BO, CY, 50, 20))
                .as("a third player is no part of it")
                .isEqualTo(50);
        assertThat(duels.onHit(BO, ANA, 50, 15))
                .as("the killing blow leaves one point")
                .isEqualTo(14);
        assertThat(duels.opponent(ANA)).isEmpty();
        assertThat(signals).containsExactly("1 duel:win", "2 duel:loss");

        duels.challenge(ANA, BO);
        now = now.plusSeconds(31);
        assertThat(duels.accept(BO).error().code()).as("the challenge lapsed").isEqualTo("Duels.NoChallenge");
        duels.challenge(ANA, BO);
        duels.accept(BO);
        duels.forget(BO);
        assertThat(signals).as("leaving loses").endsWith("1 duel:win", "2 duel:loss");
        assertThat(duels.giveUp(ANA)).isFalse();
        int told = signals.size();
        duels.forget(BO);
        assertThat(signals).as("Hytale can tell of one leave twice").hasSize(told);
    }

    @Test
    void aNoticeThatFailsCostsTheDuelNeitherItsOtherNoticeNorItsSignals() {
        List<PlayerId> told = new ArrayList<>();
        DuelService duels = new DuelService(
                (player, signal) -> signals.add(player.value().toString().substring(35) + " " + signal),
                (player, body) -> {
                    told.add(player);
                    if (body.fallbackText().equals("You won.")) {
                        throw new IllegalStateException("broken notice");
                    }
                },
                clock);
        duels.challenge(ANA, BO);
        duels.accept(BO);
        told.clear();

        assertThatThrownBy(() -> duels.giveUp(BO)).hasMessage("broken notice");

        assertThat(told).containsExactly(ANA, BO);
        assertThat(signals).containsExactly("1 duel:win", "2 duel:loss");
    }

    @Test
    void aPlaceIsTravelledToOnceFoundForItsFeeAndOnlyAJourneyThatBeganIsPaidFor() {
        Map<PlayerId, Waypoint.State> saved = new HashMap<>();
        double[] coin = {60, 0};
        boolean[] open = {true};
        boolean[] breaks = {false};
        List<String> sent = new ArrayList<>();
        TravelService travel = new TravelService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public Waypoint.State load(PlayerId player) {
                        return saved.getOrDefault(player, Waypoint.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Waypoint.State state) {
                        saved.put(player, state);
                    }
                },
                (player, to) -> {
                    if (breaks[0]) {
                        throw new IllegalStateException("no world");
                    }
                    if (open[0]) {
                        sent.add(to.id());
                    }
                    return open[0];
                },
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return coin[0];
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        if (amount > 0 && (coin[0] < amount || coin[1] > 0) || amount < 0 && coin[1] < 0) {
                            return false;
                        }
                        coin[0] -= amount;
                        return true;
                    }
                },
                (player, signal) -> signals.add(signal),
                (player, title, body) -> {});
        travel.register(new Waypoint("home", "Home", "", 0, 64, 0, Optional.empty(), true));
        travel.register(new Waypoint("town", "Town", "", 9, 64, 9, Optional.of(new Cost("coin", 50)), false));

        assertThat(travel.travel(ANA, "nowhere").error().code()).isEqualTo("Travel.Unknown");
        assertThat(travel.travel(ANA, "home").isSuccess())
                .as("known to all from the start")
                .isTrue();
        assertThat(travel.travel(ANA, "town").error().code()).isEqualTo("Travel.NotFound");
        assertThat(travel.discover(ANA, "town")).isTrue();
        assertThat(travel.discover(ANA, "town")).as("found once").isFalse();
        assertThat(signals).containsExactly("discover:town");

        open[0] = false;
        assertThat(travel.travel(ANA, "town").error().code()).isEqualTo("Travel.Failed");
        assertThat(coin[0]).as("a journey that did not begin costs nothing").isEqualTo(60);
        open[0] = true;
        breaks[0] = true;
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> travel.travel(ANA, "town"))
                .hasMessage("no world");
        assertThat(coin[0]).as("nor does one that broke").isEqualTo(60);
        breaks[0] = false;
        assertThat(travel.travel(ANA, "town").isSuccess()).isTrue();
        assertThat(coin[0]).isEqualTo(10);
        assertThat(travel.travel(ANA, "town").error().code()).isEqualTo("Travel.Fee");
        coin[0] = 60;
        coin[1] = 1;
        assertThat(travel.travel(ANA, "town").error().code()).isEqualTo("Travel.Fee");
        assertThat(sent).containsExactly("home", "town");

        java.util.List<String> log = new java.util.ArrayList<>();
        travel.log(log::add);
        open[0] = false;
        coin[0] = 60;
        coin[1] = -1;
        travel.travel(ANA, "town");
        assertThat(log).singleElement().asString().contains(ANA.value().toString(), "50", "coin", "town");
    }
}
