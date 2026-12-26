package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class HunterVisitsTest {

    private static final Instant NOW = Instant.parse("2026-12-26T22:00:00Z");
    private static final PlayerId PLAYER = PlayerId.of(UUID.randomUUID());
    private static final UUID STRANGER = UUID.randomUUID();
    private final Map<PlayerId, Long> saved = new HashMap<>();
    private final StateStore<Long> store = new StateStore<>() {
        @Override
        public Long load(PlayerId player) {
            return saved.getOrDefault(player, Long.MIN_VALUE);
        }

        @Override
        public void save(PlayerId player, Long time) {
            saved.put(player, time);
        }
    };
    private final HunterVisits visits = new HunterVisits(store);

    @Test
    void levelTenAboveTheTopQualifiesAndTheHunterMatchesIt() {
        assertThat(HunterVisits.strong(29, 20, 10)).isFalse();
        assertThat(HunterVisits.strong(30, 20, 10)).isTrue();
        assertThat(HunterVisits.strong(30, 20, 11)).isFalse();
        assertThat(HunterVisits.strong(Integer.MAX_VALUE, Integer.MAX_VALUE, 10))
                .isFalse();
        assertThat(visits.start(
                        PLAYER, "den", 29, 20, 10, 30, List.of("Wolf"), "Wolf"::equals, true, false, false, 0, NOW))
                .isEmpty();
        assertThat(start(visits, NOW))
                .hasValueSatisfying(visit -> assertThat(visit.level()).isEqualTo(30));
    }

    @Test
    void choosesOnlyKnownRolesListedByThePack() {
        assertThat(attempt(List.of(), true, false, false, 0)).isEmpty();
        assertThat(attempt(List.of("unregistered"), true, false, false, 0)).isEmpty();
        assertThat(attempt(List.of("unregistered", "Wolf"), true, false, false, 0))
                .hasValueSatisfying(visit -> assertThat(visit.role()).isEqualTo("Wolf"));
    }

    @Test
    void onlyOccasionalRollsBringAVisit() {
        assertThat(attempt(List.of("Wolf"), true, false, false, 0.9)).isEmpty();
        assertThat(attempt(List.of("Wolf"), true, false, false, 0)).isPresent();
    }

    @Test
    void unreachableShelteredAndFrozenPlayersDrawNoVisit() {
        assertThat(attempt(List.of("Wolf"), false, false, false, 0)).isEmpty();
        assertThat(attempt(List.of("Wolf"), true, true, false, 0)).isEmpty();
        assertThat(attempt(List.of("Wolf"), true, false, true, 0)).isEmpty();
        assertThat(saved).isEmpty();
    }

    @Test
    void onlyOneBodyMayExistEvenIfItsCooldownHasElapsed() {
        var visit = start(visits, NOW).orElseThrow(AssertionError::new);
        assertThat(start(visits, NOW.plusSeconds(1800))).isEmpty();
        assertThat(visits.leave(PLAYER)).hasValue(visit.body());
        assertThat(start(visits, NOW.plusSeconds(1800))).isEmpty();
        visits.removed(visit.body());
        assertThat(start(visits, NOW.plusSeconds(1800))).isPresent();
    }

    @Test
    void cooldownSurvivesRestartAndAnOldBodyIsNotRecognized() {
        var visit = start(visits, NOW).orElseThrow(AssertionError::new);
        var restarted = new HunterVisits(store);
        assertThat(restarted.visit(visit.body())).isEmpty();
        assertThat(start(restarted, NOW.plusSeconds(1799))).isEmpty();
        assertThat(start(restarted, NOW.plusSeconds(1800))).isPresent();
    }

    @Test
    void aCustomizedCooldownMeasuresFromTheLastAttempt() {
        var visit = start(visits, NOW).orElseThrow(AssertionError::new);
        visits.removed(visit.body());
        assertThat(visits.start(
                        PLAYER,
                        "den",
                        30,
                        20,
                        10,
                        2,
                        List.of("Wolf"),
                        "Wolf"::equals,
                        true,
                        false,
                        false,
                        0,
                        NOW.plusSeconds(119)))
                .isEmpty();
        assertThat(visits.start(
                        PLAYER,
                        "den",
                        30,
                        20,
                        10,
                        2,
                        List.of("Wolf"),
                        "Wolf"::equals,
                        true,
                        false,
                        false,
                        0,
                        NOW.plusSeconds(120)))
                .isPresent();
    }

    @Test
    void onlyStrongKillersCanReceiveHunterRewards() {
        var visit = start(visits, NOW).orElseThrow(AssertionError::new);
        assertThat(visits.rewards(visit.body(), () -> 29, ignored -> 20, () -> 10))
                .isFalse();
        assertThat(visits.rewards(visit.body(), () -> 30, ignored -> 20, () -> 10))
                .isTrue();
        assertThat(visits.rewards(visit.body(), () -> 30, ignored -> 21, () -> 10))
                .isFalse();
        assertThat(visits.rewards(UUID.randomUUID(), () -> 1, ignored -> 20, () -> 10))
                .isTrue();
    }

    @Test
    void visitExpiresEvenWhenThePlayerStays() {
        var visit = start(visits, NOW).orElseThrow(AssertionError::new);
        assertThat(visits.retire(PLAYER, "den", true, false, false, NOW.plusSeconds(239)))
                .isEmpty();
        assertThat(visits.retire(PLAYER, "den", true, false, false, NOW.plusSeconds(240)))
                .hasValue(visit.body());
        assertThat(visits.hunts(visit.body(), PLAYER.value())).isFalse();
    }

    @Test
    void visitsEndOnWorldChangeDeathProtectionOrFreeze() {
        assertRetires("other", true, false, false);
        assertRetires("den", false, false, false);
        assertRetires("den", true, true, false);
        assertRetires("den", true, false, true);
    }

    @Test
    void itTargetsItsPlayerAndRetaliatesOnlyAfterBeingHit() {
        var visit = start(visits, NOW).orElseThrow(AssertionError::new);
        assertThat(visits.hunts(visit.body(), PLAYER.value())).isTrue();
        assertThat(visits.hunts(visit.body(), STRANGER)).isFalse();
        visits.struck(visit.body(), STRANGER);
        assertThat(visits.hunts(visit.body(), STRANGER)).isTrue();
        assertThat(visits.hunts(visit.body(), UUID.randomUUID())).isFalse();
        visits.removed(visit.body());
        assertThat(visits.visit(visit.body())).isEmpty();
    }

    @Test
    void evenAnAllowedTargetCannotBeHitOnProtectedLandOrWhileThePlayerIsFrozen() {
        var body = start(visits, NOW).orElseThrow(AssertionError::new).body();
        assertThat(visits.mayStrike(body, PLAYER.value(), false, false)).isTrue();
        assertThat(visits.mayStrike(body, STRANGER, false, false)).isFalse();
        assertThat(visits.mayStrike(body, PLAYER.value(), true, false)).isFalse();
        assertThat(visits.mayStrike(body, PLAYER.value(), false, true)).isFalse();
    }

    private void assertRetires(String world, boolean reachable, boolean sheltered, boolean frozen) {
        saved.clear();
        var visit = start(visits, NOW).orElseThrow(AssertionError::new);
        assertThat(visits.retire(PLAYER, world, reachable, sheltered, frozen, NOW))
                .hasValue(visit.body());
        visits.removed(visit.body());
    }

    private Optional<HunterVisits.Visit> attempt(
            List<String> roles, boolean reachable, boolean sheltered, boolean frozen, double roll) {
        return visits.start(
                PLAYER, "den", 30, 20, 10, 30, roles, "Wolf"::equals, reachable, sheltered, frozen, roll, NOW);
    }

    private static Optional<HunterVisits.Visit> start(HunterVisits service, Instant now) {
        return service.start(
                PLAYER, "den", 30, 20, 10, 30, List.of("Wolf"), "Wolf"::equals, true, false, false, 0, now);
    }
}
