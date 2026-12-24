package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.EncountersApi.Paid;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class EncounterServiceTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final PlayerId CY = PlayerId.of(new UUID(0, 3));
    private static final Home.Spot HERE = new Home.Spot("default", 1, 2, 3);
    private static final UUID RUN = new UUID(0, 0xe1);
    private static final UUID NEXT_RUN = new UUID(0, 0xe2);
    private static final List<Action> PRIZE = List.of(new Action.Xp(50));

    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private final Set<PlayerId> offline = new HashSet<>();
    private final Set<PlayerId> failing = new HashSet<>();
    private final Map<PlayerId, EncounterReward.State> saved = new HashMap<>();
    private final List<String> signals = new ArrayList<>();
    private final List<PlayerId> prizes = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final List<Paid> news = new ArrayList<>();

    private EncounterService encounters = service();

    private EncounterService service() {
        return new EncounterService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public EncounterReward.State load(PlayerId player) {
                        return saved.getOrDefault(player, EncounterReward.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, EncounterReward.State state) {
                        saved.put(player, state);
                    }
                },
                player -> !offline.contains(player),
                (player, signal) -> {
                    if (failing.contains(player)) {
                        throw new IllegalStateException("broken");
                    }
                    signals.add(player.value().getLeastSignificantBits() + " " + signal);
                },
                (player, actions) -> {
                    if (actions.equals(PRIZE)) {
                        prizes.add(player);
                    }
                },
                new Clock() {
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
                },
                (message, cause) -> errors.add(message));
    }

    private void den(Duration wait) {
        encounters.reward(new EncounterReward("mypack:den", PRIZE, wait));
    }

    private void fight(UUID run, PlayerId... players) {
        encounters.began(run, "Den", "lineage-" + run, HERE);
        for (PlayerId player : players) {
            encounters.fought("lineage-" + run, player);
        }
    }

    @Test
    void onlyThoseWhoFoughtArePaid() {
        den(EncounterReward.DEFAULT_COOLDOWN);
        encounters.onReward(news::add);
        fight(RUN, ANA, BO);
        fight(NEXT_RUN, CY);

        encounters.pay(RUN, "mypack:den");

        assertThat(encounters.fighters(RUN)).containsExactlyInAnyOrder(ANA, BO);
        assertThat(signals).containsExactlyInAnyOrder("1 encounter:mypack:den", "2 encounter:mypack:den");
        assertThat(prizes).containsExactlyInAnyOrder(ANA, BO);
        assertThat(news).containsExactly(new Paid(RUN, "Den", "mypack:den", Set.of(ANA, BO)));
    }

    @Test
    void healingAFighterCountsButHealingABystanderDoesNot() {
        fight(RUN, ANA);

        encounters.healed(BO, ANA);
        encounters.healed(CY, PlayerId.of(new UUID(0, 9)));

        assertThat(encounters.fighters(RUN)).containsExactlyInAnyOrder(ANA, BO);
    }

    @Test
    void aRunPaysAPlayerOnceForANameEvenWithoutAWait() {
        den(Duration.ZERO);
        fight(RUN, ANA);

        encounters.pay(RUN, "mypack:den");
        encounters.pay(RUN, "MyPack:Den");
        assertThat(prizes).containsExactly(ANA);

        fight(NEXT_RUN, ANA);
        encounters.pay(NEXT_RUN, "mypack:den");
        assertThat(prizes).containsExactly(ANA, ANA);
    }

    @Test
    void theWaitHoldsAcrossRunsAndRestarts() {
        den(Duration.ofHours(20));
        fight(RUN, ANA);
        encounters.pay(RUN, "mypack:den");

        encounters = service();
        den(Duration.ofHours(20));
        now = now.plus(Duration.ofHours(20)).minusMillis(1);
        fight(NEXT_RUN, ANA, BO);
        encounters.pay(NEXT_RUN, "mypack:den");
        assertThat(prizes).as("Bo was never paid before").containsExactly(ANA, BO);

        now = now.plusMillis(1);
        encounters.pay(NEXT_RUN, "mypack:den");
        assertThat(prizes).containsExactly(ANA, BO, ANA);
    }

    @Test
    void anotherNameHasItsOwnWait() {
        den(Duration.ofHours(20));
        fight(RUN, ANA);

        encounters.pay(RUN, "mypack:den");
        encounters.pay(RUN, "mypack:den_bonus");

        assertThat(signals).containsExactly("1 encounter:mypack:den", "1 encounter:mypack:den_bonus");
        assertThat(prizes).as("nobody registered the bonus, so it only signals").containsExactly(ANA);
    }

    @Test
    void whoeverLeftTheServerIsNotPaidAndDoesNotStartAWait() {
        den(EncounterReward.DEFAULT_COOLDOWN);
        fight(RUN, ANA, BO);
        offline.add(BO);

        encounters.pay(RUN, "mypack:den");

        assertThat(prizes).containsExactly(ANA);
        assertThat(saved).containsOnlyKeys(ANA);
    }

    @Test
    void anErrorForOnePlayerIsReportedAndTheOthersAreStillPaid() {
        den(EncounterReward.DEFAULT_COOLDOWN);
        fight(RUN, ANA, BO, CY);
        failing.add(BO);

        encounters.pay(RUN, "mypack:den");

        assertThat(prizes).containsExactlyInAnyOrder(ANA, CY);
        assertThat(errors).singleElement().asString().contains("mypack:den", BO.toString());
    }

    @Test
    void anEndedRunForgetsWhoFought() {
        den(EncounterReward.DEFAULT_COOLDOWN);
        fight(RUN, ANA);

        encounters.ended(RUN);
        encounters.fought("lineage-" + RUN, BO);
        encounters.pay(RUN, "mypack:den");

        assertThat(encounters.fighters(RUN)).isEmpty();
        assertThat(prizes).isEmpty();
    }

    @Test
    void aBrokenListenerDoesNotStopTheNextOne() {
        encounters.onReward(paid -> {
            throw new NoClassDefFoundError("gone");
        });
        encounters.onReward(news::add);
        fight(RUN, ANA);

        encounters.pay(RUN, "mypack:den");

        assertThat(news).hasSize(1);
        assertThat(errors).hasSize(1);
    }
}
