package net.ofatech.helixcore.domain.model.rival;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RivalBodyTest {

    private final List<double[]> tried = new ArrayList<>();

    private boolean place(double chance, boolean stands) {
        return RivalBody.appear(100, -50, () -> chance, (x, z) -> {
            tried.add(new double[] {x, z});
            return stands;
        });
    }

    @Test
    void itAppearsBetweenTwentyFourAndFortyBlocksFromItsPlayer() {
        assertThat(place(0, true)).isTrue();
        assertThat(place(0.25, true)).isTrue();
        assertThat(place(Math.nextDown(1.0), true)).isTrue();

        assertThat(tried.get(0)).containsExactly(new double[] {124, -50}, offset(1e-6));
        assertThat(tried.get(1)).containsExactly(new double[] {100, -22}, offset(1e-6));
        assertThat(tried.get(2)).containsExactly(new double[] {140, -50}, offset(1e-6));
    }

    @Test
    void itTriesSixteenPlacesAndThenStaysAway() {
        assertThat(place(0.5, false)).isFalse();
        assertThat(tried).hasSize(16);
    }

    @Test
    void aBlowIsDeadlyWhenItsRoundedAmountReachesTheLeastHealth() {
        assertThat(RivalBody.deadly(10, 0, 9.4f)).isFalse();
        assertThat(RivalBody.deadly(10, 0, 9.5f)).isTrue();
        assertThat(RivalBody.deadly(10, 2, 7.4f)).isFalse();
        assertThat(RivalBody.deadly(10, 2, 8)).isTrue();
    }

    @Test
    void aScarSwapsOnlyWhatTheModelHas() {
        Map<String, Map<String, String>> model = Map.of("Face", Map.of("Plain", "", "Burn", ""));
        Map<String, String> worn = Map.of("Face", "Plain", "Ears", "Long");

        assertThat(RivalBody.shown(worn, model, Map.of("Face", "Burn")))
                .isEqualTo(Map.of("Face", "Burn", "Ears", "Long"));
        assertThat(RivalBody.shown(worn, model, Map.of("Face", "Cut", "Tail", "Burn")))
                .isEqualTo(worn);
        assertThat(RivalBody.shown(null, model, Map.of("Face", "Burn"))).isEqualTo(Map.of("Face", "Burn"));
    }

    @org.junit.jupiter.api.Test
    void aCampMemberACalledCreatureAndARivalWereMadeForSomeone() {
        org.assertj.core.api.Assertions.assertThat(RivalBody.spawnedFor(false, false, false))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(RivalBody.spawnedFor(true, false, false))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(RivalBody.spawnedFor(false, true, false))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(RivalBody.spawnedFor(false, false, true))
                .isTrue();
    }

    @org.junit.jupiter.api.Test
    void anArrivingRivalGoesForItsPlayerInTheStateItsRoleHas() {
        // Idle does not look at a target it was given, so the state has to change with it.
        org.assertj.core.api.Assertions.assertThat(
                        RivalBody.chase(java.util.Set.of("Idle", "Alerted", "Combat")::contains))
                .contains("Combat");
        org.assertj.core.api.Assertions.assertThat(RivalBody.chase(java.util.Set.of("Idle", "Alerted")::contains))
                .contains("Alerted");
        org.assertj.core.api.Assertions.assertThat(RivalBody.chase(java.util.Set.of("Idle", "Flee")::contains))
                .isEmpty();
    }

    @org.junit.jupiter.api.Test
    void aRivalComesOnlyForALivingPlayerOutsideAnInstance() {
        org.assertj.core.api.Assertions.assertThat(RivalBody.reachable(false, false))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(RivalBody.reachable(true, false))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(RivalBody.reachable(false, true))
                .isFalse();
    }

    @Test
    void onlyTheirOwnClaimAndOpenLandDoNotShelterAPlayer() {
        var ana = net.ofatech.controlcore.domain.model.PlayerId.of(java.util.UUID.randomUUID());
        var bo = net.ofatech.controlcore.domain.model.PlayerId.of(java.util.UUID.randomUUID());

        assertThat(RivalBody.sheltered(false, java.util.Optional.empty(), ana)).isFalse();
        assertThat(RivalBody.sheltered(false, claim(java.util.Optional.of(ana)), ana))
                .isFalse();
        assertThat(RivalBody.sheltered(false, claim(java.util.Optional.of(bo)), ana))
                .isTrue();
        assertThat(RivalBody.sheltered(false, claim(java.util.Optional.empty()), ana))
                .isTrue();
        assertThat(RivalBody.sheltered(true, java.util.Optional.empty(), ana)).isTrue();
    }

    private static java.util.Optional<net.ofatech.controlcore.domain.model.claim.ClaimInfo> claim(
            java.util.Optional<net.ofatech.controlcore.domain.model.PlayerId> owner) {
        return java.util.Optional.of(new net.ofatech.controlcore.domain.model.claim.ClaimInfo(
                "Land", owner, false, java.util.Optional.empty()));
    }
}
