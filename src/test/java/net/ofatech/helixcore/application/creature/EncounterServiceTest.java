package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.EncountersApi;
import net.ofatech.helixcore.api.EncountersApi.Paid;
import net.ofatech.helixcore.api.HelixCoreApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.creature.EncounterScale;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.EncounterWorld;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonPacks;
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
    void anOwnerWhoFightsOnlyThroughACreatureIsPaidOnceAndOnlyWhereTheyAreNear() {
        den(EncounterReward.DEFAULT_COOLDOWN);
        encounters.began(RUN, "Den", "lineage", HERE);
        encounters.began(NEXT_RUN, "Den", "lineage", HERE);

        // Who the game has around each run.
        Function<UUID, Collection<UUID>> around = run -> run.equals(RUN) ? Set.of(ANA.value()) : Set.of();
        encounters.foughtThrough("lineage", ANA, around);
        encounters.foughtThrough("lineage", ANA, around);
        encounters.foughtThrough("lineage", BO, around);

        assertThat(encounters.fighters(RUN)).containsExactly(ANA);
        assertThat(encounters.fighters(NEXT_RUN)).isEmpty();
        encounters.pay(RUN, "mypack:den");
        assertThat(prizes).containsExactly(ANA);
    }

    @Test
    void healingAFighterCountsButHealingABystanderDoesNot() {
        fight(RUN, ANA);

        encounters.healed(BO, ANA);
        encounters.healed(CY, PlayerId.of(new UUID(0, 9)));

        assertThat(encounters.fighters(RUN)).containsExactlyInAnyOrder(ANA, BO);
    }

    @Test
    void onlyWhoeverIsStillThereAndWasPaidTooRecentlyIsToldSo() {
        EncounterReward reward = new EncounterReward("rival:defeated", PRIZE, EncounterReward.DEFAULT_COOLDOWN);
        List<PlayerId> told = new ArrayList<>();
        offline.add(BO);

        assertThat(encounters.payOne(ANA, reward, "rival:defeated", () -> told.add(ANA)))
                .isTrue();
        assertThat(encounters.payOne(BO, reward, "rival:defeated", () -> told.add(BO)))
                .as("a helper who left before the end is not paid")
                .isFalse();
        assertThat(told).isEmpty();
        assertThat(encounters.payOne(ANA, reward, "rival:defeated", () -> told.add(ANA)))
                .isFalse();

        assertThat(prizes).containsExactly(ANA);
        assertThat(told).containsExactly(ANA);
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
    void aBlowMakesAFighterOfThePlayerWhoFacedTheCreature() {
        encounters.began(RUN, "Den", "den", HERE);
        Function<UUID, Collection<UUID>> around = run -> Set.of(CY.value());

        encounters.struck(ANA.value(), BO.value(), "den", "den", () -> null, around);
        encounters.struck(ANA.value(), null, null, null, () -> null, around);
        assertThat(encounters.fighters(RUN)).isEmpty();
        encounters.struck(ANA.value(), null, null, "den", () -> null, around);
        assertThat(encounters.fighters(RUN)).containsExactly(ANA);
        encounters.struck(null, BO.value(), "den", null, () -> null, around);
        assertThat(encounters.fighters(RUN)).containsExactlyInAnyOrder(ANA, BO);
        // A creature of nobody on the encounter's, then one of a player's.
        encounters.struck(null, null, null, "den", () -> null, around);
        assertThat(encounters.fighters(RUN)).hasSize(2);
        encounters.struck(null, null, null, "den", CY::value, around);
        assertThat(encounters.fighters(RUN)).containsExactlyInAnyOrder(ANA, BO, CY);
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

    private final List<String> flags = new ArrayList<>();

    @Test
    void beatenTellsWhoFoughtAndRaisesTheFlagOnceInARunAlsoWhenNobodyIsPaid() {
        List<Object> told = new ArrayList<>();
        encounters.beatenFlag(flags::add);
        encounters.onBeaten(told::add);
        fight(RUN, ANA, BO);

        encounters.beaten(RUN);
        encounters.beaten(RUN);
        encounters.beaten(NEXT_RUN);

        assertThat(told).containsExactly(new EncountersApi.Beaten(RUN, "Den", Set.of(ANA, BO)));
        assertThat(flags).containsExactly("beaten:Den");
    }

    @Test
    void aFlagThatCannotBeRaisedDoesNotSilenceTheListeners() {
        List<Object> told = new ArrayList<>();
        encounters.beatenFlag(name -> {
            throw new IllegalStateException("disk full");
        });
        encounters.onBeaten(told::add);
        fight(RUN, ANA);

        encounters.beaten(RUN);

        assertThat(told).hasSize(1);
        assertThat(errors).hasSize(1);
    }

    @Test
    void aPhaseOfTheFileReachesTheListeners() {
        List<Object> told = new ArrayList<>();
        encounters.onPhase(told::add);
        fight(RUN, ANA);

        encounters.phase(RUN, "enraged");
        encounters.phase(NEXT_RUN, "enraged");

        assertThat(told).containsExactly(new EncountersApi.Phase(RUN, "Den", "enraged"));
    }

    @Test
    void aPhaseIsSetInTheWorldOfTheRun() {
        List<String> asked = new ArrayList<>();
        encounters.world(new EncounterWorld() {
            @Override
            public List<String> installed() {
                return List.of("Den");
            }

            @Override
            public CompletableFuture<Optional<UUID>> start(String encounter, Home.Spot at) {
                return CompletableFuture.completedFuture(Optional.empty());
            }

            @Override
            public CompletableFuture<Boolean> stop(UUID run, String world) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<Boolean> phase(UUID run, String world, String state) {
                asked.add(world + " " + state);
                return CompletableFuture.completedFuture(true);
            }
        });
        fight(RUN, ANA);

        assertThat(encounters.setPhase(RUN, "enraged").join()).isTrue();
        assertThat(encounters.setPhase(NEXT_RUN, "enraged").join()).isFalse();
        assertThat(asked).containsExactly("default enraged");
    }

    @Test
    void aLineageIsAnEncountersOnlyWhileThatEncounterRuns() {
        fight(RUN, ANA);

        assertThat(encounters.isRunning("lineage-" + RUN)).isTrue();
        assertThat(encounters.isRunning("helixcore:" + ANA.value())).isFalse();
        encounters.ended(RUN);
        assertThat(encounters.isRunning("lineage-" + RUN)).isFalse();
    }

    @Test
    void aPackSaysHowAnEncounterGrows() {
        var api = (HelixCoreApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {HelixCoreApi.class}, (proxy, method, args) -> encounters);

        assertThat(new JsonPacks(api).load("scales.json", """
                {"encounterScales": [{"encounter": "Den", "most": 3,
                    "perPlayer": [{"trait": "helixcore:max-health", "base": 5, "perPoint": 10}]}]}""")).isEmpty();

        assertThat(encounters.scaling("Den", 2))
                .containsExactly(new Contribution.TraitBonus("helixcore:max-health", 25));
    }

    @Test
    void creaturesGrowWithThePlayersBeyondTheFirstUpToTheMost() {
        String lineage = "lineage-" + RUN;
        fight(RUN, ANA);
        assertThat(encounters.growth(lineage, run -> 4))
                .as("nothing grows without a scale")
                .isEmpty();

        var scale = encounters.scale(
                "mymod", 0, new EncounterScale("den", List.of(new Scaling("helixcore:max-health", 0, 50)), 2));

        assertThat(encounters.growth(lineage, run -> run.equals(RUN) ? 2 : 99))
                .contains(new EncounterService.Growth("Den", 1));
        assertThat(encounters.growth(lineage, run -> 9).orElseThrow().extra()).isEqualTo(2);
        assertThat(encounters.growth(lineage, run -> 0).orElseThrow().extra()).isZero();
        assertThat(encounters.growth("lineage-unknown", run -> 4)).isEmpty();
        assertThat(encounters.scaling("Den", 2))
                .containsExactly(new Contribution.TraitBonus("helixcore:max-health", 100));
        assertThat(encounters.scaling("Den", 9))
                .as("a saved count above a lowered most")
                .containsExactly(new Contribution.TraitBonus("helixcore:max-health", 100));

        scale.close();
        assertThat(encounters.scaling("Den", 2)).isEmpty();
    }

    @Test
    void aCreatureIsGrownOnceAndKeepsWhatItGot() {
        var saved = new EncounterService.Growth("Den", 1);
        var later = new EncounterService.Growth("Den", 2);
        var kept = new java.util.ArrayList<EncounterService.Growth>();

        assertThat(EncounterService.once(java.util.Optional.of(saved), () -> java.util.Optional.of(later), kept::add))
                .contains(saved);
        assertThat(kept).isEmpty();

        assertThat(EncounterService.once(java.util.Optional.empty(), () -> java.util.Optional.of(later), kept::add))
                .contains(later);
        assertThat(kept).containsExactly(later);

        assertThat(EncounterService.once(
                        java.util.Optional.<EncounterService.Growth>empty(), java.util.Optional::empty, kept::add))
                .isEmpty();
        assertThat(kept).containsExactly(later);
    }

    @org.junit.jupiter.api.Test
    void stoppingARunTakesOnlyWhatItSpawnedAndNoPlayer() {
        org.assertj.core.api.Assertions.assertThat(EncounterService.goesWith("run", "run", false))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(EncounterService.goesWith("run", "run", true))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(EncounterService.goesWith("run", "other", false))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(EncounterService.goesWith("run", null, false))
                .isFalse();
    }

    @org.junit.jupiter.api.Test
    void aCancelledOrEmptyHitDoesNotCount() {
        org.assertj.core.api.Assertions.assertThat(net.ofatech.helixcore.application.summon.Strikes.counts(false, 1))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(net.ofatech.helixcore.application.summon.Strikes.counts(true, 1))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(net.ofatech.helixcore.application.summon.Strikes.counts(false, 0))
                .isFalse();
    }
}
