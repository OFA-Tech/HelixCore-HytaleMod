package net.ofatech.helixcore.application.ability;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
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
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.Charge;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.combo.Combo;
import net.ofatech.helixcore.domain.model.combo.ComboMatch;
import net.ofatech.helixcore.domain.model.combo.ComboStep;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AbilityServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final Duration GAP = Duration.ofMillis(600);

    private final List<String> log = new ArrayList<>();
    private final FakeEnergy energy = new FakeEnergy();
    private final MemoryStore store = new MemoryStore();
    private final TestClock clock = new TestClock();
    private AbilityService abilities = new AbilityService(TestTables.fresh(), store, energy, clock);

    private final class Logged extends Ability {

        private final Optional<Cost> cost;

        Logged(String id, Activation activation, Cost cost) {
            super(id, activation);
            this.cost = Optional.ofNullable(cost);
        }

        @Override
        public Optional<Cost> cost() {
            return cost;
        }

        @Override
        public void onUse(PlayerId player, AbilityUse use) {
            net.ofatech.helixcore.application.Locks.note(energy.locked, "onUse");
            log.add(id() + " " + use.kind());
        }

        @Override
        public void onCombo(PlayerId player, ComboMatch match) {
            log.add(id() + " COMBO" + (match.perfect() ? " PERFECT" : ""));
        }
    }

    @org.junit.jupiter.api.AfterEach
    void nothingLeftTheServiceUnderALock() {
        net.ofatech.helixcore.application.Locks.assertNone(energy.locked);
    }

    @BeforeEach
    void register() {
        register(abilities);
        energy.amounts.put("mana", 100.0);
    }

    private void register(AbilityService service) {
        service.register(new Logged("demo:jab", Activation.PRESS, null));
        service.register(new Logged("demo:kick", Activation.PRESS, new Cost("mana", 30)));
        service.register(new Logged("demo:aura", Activation.TOGGLE, null));
        service.register(new Logged("demo:uppercut", Activation.PRESS, null));
        service.register(new Combo(
                "demo:finisher",
                List.of(ComboStep.of("demo:jab", GAP), ComboStep.of("demo:jab", GAP), ComboStep.of("demo:kick", GAP)),
                "demo:uppercut"));
    }

    private static void untilStopped(Thread thread) {
        while (thread.getState() != Thread.State.BLOCKED && thread.getState() != Thread.State.TERMINATED) {
            Thread.onSpinWait();
        }
    }

    // Holding a slot key: the release is the second press.
    private void wave(double fizzleBefore, double cancelAfter) {
        abilities.register(new Ability("demo:wave", Activation.CHARGE) {
            @Override
            public Optional<Cost> cost() {
                return Optional.of(new Cost("mana", 40));
            }

            @Override
            public Charge charge() {
                return new Charge(
                        List.of(new Charge.Tier(0, 0.25), new Charge.Tier(1, 1), new Charge.Tier(2, 2)),
                        fizzleBefore,
                        cancelAfter);
            }

            @Override
            public void onUse(PlayerId player, AbilityUse use) {
                log.add("wave " + use.kind() + " tier " + use.tier());
            }
        });
        abilities.grant(ANA, "demo:wave");
        abilities.setSlot(ANA, 1, "demo:wave");
        abilities.setSlot(ANA, 2, "demo:wave");
    }

    private boolean charging() {
        return abilities.charging(ANA, "demo:wave").isPresent();
    }

    @Test
    void lettingGoFiresAtTheStepHeldAndTakesTheEnergyThen() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(1200);
        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);

        assertThat(abilities.releaseSlot(ANA, 1, false).orElseThrow().value().tier())
                .isEqualTo(1);
        assertThat(energy.amounts.get("mana")).isEqualTo(60.0);
        assertThat(charging()).isFalse();
    }

    @Test
    void aTapStartsTheChargeAndTheSecondPressFiresItAndIgnoresItsOwnRelease() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(299);
        assertThat(abilities.releaseSlot(ANA, 1, false)).isEmpty();
        assertThat(charging()).isTrue();

        clock.advance(2000);
        assertThat(abilities.pressSlot(ANA, 1).value().tier()).isEqualTo(2);
        clock.advance(1000);
        assertThat(abilities.releaseSlot(ANA, 1, false)).isEmpty();
        assertThat(charging()).isFalse();
    }

    @Test
    void holdingThreeHundredMillisecondsIsAHold() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(300);

        assertThat(abilities.releaseSlot(ANA, 1, false)).isPresent();
        assertThat(charging()).isFalse();
    }

    @Test
    void aCancelledHoldSpendsNothing() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(1200);

        assertThat(abilities.releaseSlot(ANA, 1, true)).isEmpty();
        assertThat(charging()).isFalse();
        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);
    }

    @Test
    void aHoldBrokenOffUnderThreeHundredMillisecondsIsStillATap() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(299);

        assertThat(abilities.releaseSlot(ANA, 1, true)).isEmpty();
        assertThat(charging()).isTrue();
    }

    @Test
    void aHoldBrokenOffAtThreeHundredMillisecondsDropsTheCharge() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(300);

        assertThat(abilities.releaseSlot(ANA, 1, true)).isEmpty();
        assertThat(charging()).isFalse();
        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);
    }

    @Test
    void aDeathDropsTheChargeAndTheReleaseAfterItDoesNothing() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(1200);
        abilities.dropCharges(ANA);

        assertThat(charging()).isFalse();
        assertThat(abilities.releaseSlot(ANA, 1, false)).isEmpty();
        assertThat(charging()).isFalse();
        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);
    }

    @Test
    void tooLittleEnergyAtReleaseLosesTheCharge() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(1200);
        energy.amounts.put("mana", 1.0);

        assertThat(abilities.releaseSlot(ANA, 1, false).orElseThrow().error().code())
                .isEqualTo("Ability.NotEnoughEnergy");
        assertThat(charging()).isFalse();
        assertThat(energy.amounts.get("mana")).isEqualTo(1.0);
    }

    @Test
    void theWindowOfAChargeHoldsForALetGoToo() {
        wave(1, 2);
        abilities.pressSlot(ANA, 1);
        clock.advance(500);
        assertThat(abilities.releaseSlot(ANA, 1, false).orElseThrow().error().code())
                .isEqualTo("Ability.ChargeTooShort");

        abilities.pressSlot(ANA, 1);
        clock.advance(2500);
        assertThat(abilities.releaseSlot(ANA, 1, false).orElseThrow().error().code())
                .isEqualTo("Ability.ChargeLost");
        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);
    }

    @Test
    void anAbilityTakenAwayMidHoldIsNotUsed() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(1200);
        abilities.revoke(ANA, "demo:wave");
        abilities.releaseSlot(ANA, 1, false);

        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);
        assertThat(log).containsExactly("wave CHARGING tier 0");
    }

    @Test
    void aPlayerWhoLeftMidHoldUsesNothing() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(1200);
        abilities.forget(ANA);

        assertThat(abilities.releaseSlot(ANA, 1, false)).isEmpty();
        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);
    }

    @Test
    void aKeyLetGoAfterAnotherSlotFiredItsChargeStartsNoNewOne() {
        wave(0, 0);
        abilities.pressSlot(ANA, 1);
        clock.advance(400);
        abilities.pressSlot(ANA, 2);
        clock.advance(400);

        assertThat(abilities.releaseSlot(ANA, 2, false)).isEmpty();
        assertThat(abilities.releaseSlot(ANA, 1, false)).isEmpty();
        assertThat(charging()).isFalse();
    }

    @Test
    void aReleaseThatArrivesBeforeItsPressLeavesNoChargeRunning() {
        wave(0, 0);
        abilities.releaseSlot(ANA, 1, false);
        clock.advance(10);
        abilities.pressSlot(ANA, 1);

        assertThat(charging()).isFalse();
        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);
    }

    @Test
    void anOldReleaseWithNoPressDoesNotCancelALaterOne() {
        wave(0, 0);
        abilities.releaseSlot(ANA, 1, false);
        clock.advance(300);
        abilities.pressSlot(ANA, 1);

        assertThat(charging()).isTrue();
    }

    @Test
    void aReleaseThatArrivesWhileThePressIsStillRunningIsNotLost() {
        wave(0, 0);
        abilities.beforeUse((player, ability) -> {
            clock.advance(300);
            abilities.releaseSlot(ANA, 1, true);
            return Optional.empty();
        });
        abilities.pressSlot(ANA, 1);

        assertThat(charging()).isFalse();
    }

    @Test
    void leavingWaitsForWhoeverHoldsTheSession() throws InterruptedException {
        Thread leaving = new Thread(() -> abilities.forget(ANA));
        List<Thread.State> seen = new ArrayList<>();
        store.during = () -> {
            leaving.start();
            untilStopped(leaving);
            seen.add(leaving.getState());
        };

        abilities.grant(ANA, "demo:jab");
        leaving.join();

        assertThat(seen).containsExactly(Thread.State.BLOCKED);
    }

    // The call waits for a session that is then left, and must reach the one that replaces it.
    private void duringALeave(Runnable call) throws InterruptedException {
        Thread late = new Thread(call);
        store.during = () -> {
            late.start();
            untilStopped(late);
            abilities.forget(ANA);
        };
        abilities.grant(ANA, "demo:jab");
        late.join();
    }

    @Test
    void aGrantThatMeetsALeaveIsMadeOnTheNextSession() throws InterruptedException {
        List<Boolean> answer = new ArrayList<>();
        duringALeave(() -> answer.add(abilities.grant(ANA, "demo:kick").isSuccess()));

        assertThat(answer).containsExactly(true);
        assertThat(store.saved.get(ANA).granted()).contains("demo:kick", "demo:jab");
    }

    @Test
    void aSlotSetAsThePlayerLeavesIsKept() throws InterruptedException {
        abilities.grant(ANA, "demo:kick");
        duringALeave(() -> abilities.setSlot(ANA, 1, "demo:kick"));

        assertThat(store.saved.get(ANA).slots()).containsEntry(1, "demo:kick");
    }

    @Test
    void aRevokeAndASwitchOffThatMeetALeaveAreStillDone() throws InterruptedException {
        abilities.grant(ANA, "demo:aura");
        abilities.grant(ANA, "demo:kick");
        abilities.use(ANA, "demo:aura");

        duringALeave(() -> abilities.switchOff(ANA, "demo:aura"));
        assertThat(store.saved.get(ANA).instances().get("demo:aura").toggled()).isFalse();
        duringALeave(() -> abilities.revoke(ANA, "demo:kick"));
        assertThat(store.saved.get(ANA).granted()).doesNotContain("demo:kick");
    }

    @Test
    void whatASourceGivesAndAFormsSlotsAlsoReachTheNextSession() throws InterruptedException {
        abilities.grant(ANA, "demo:kick");
        abilities.setSlot(ANA, 1, "demo:kick");

        duringALeave(() -> abilities.setSource(ANA, "genes", java.util.Set.of("demo:aura")));
        assertThat(abilities.owns(ANA, "demo:aura")).isTrue();
        duringALeave(() -> abilities.loadout(ANA, "", "wolf"));
        assertThat(store.saved.get(ANA).loadouts()).containsKey("");
    }

    @Test
    void aGrantThatMeetsALeaveTwiceSaysNothingChanged() throws InterruptedException {
        List<String> answer = new ArrayList<>();
        Thread late = new Thread(
                () -> answer.add(abilities.grant(ANA, "demo:kick").error().code()));
        var nextIsHeld = new java.util.concurrent.CountDownLatch(1);
        var go = new java.util.concurrent.CountDownLatch(1);
        Thread next = new Thread(() -> abilities.grant(ANA, "demo:aura"));
        store.during = () -> {
            late.start();
            untilStopped(late);
            abilities.forget(ANA);
            store.during = () -> {
                nextIsHeld.countDown();
                await(go);
                abilities.forget(ANA);
            };
            next.start();
            await(nextIsHeld);
        };

        abilities.grant(ANA, "demo:jab");
        var threads = java.lang.management.ManagementFactory.getThreadMXBean();
        while (late.isAlive()
                && threads.getThreadInfo(late.threadId()) != null
                && threads.getThreadInfo(late.threadId()).getLockOwnerId() != next.threadId()) {
            Thread.onSpinWait();
        }
        go.countDown();
        late.join();
        next.join();

        assertThat(answer).containsExactly("Ability.Interrupted");
        assertThat(store.saved.get(ANA).granted()).doesNotContain("demo:kick");
    }

    private static void await(java.util.concurrent.CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void aSessionThatWasLeftSavesNothing() throws InterruptedException {
        abilities.grant(ANA, "demo:aura");
        abilities.use(ANA, "demo:aura");
        Thread late = new Thread(() -> abilities.switchOff(ANA, "demo:aura"));
        store.during = () -> {
            late.start();
            untilStopped(late);
            abilities.forget(ANA);
            abilities.grant(ANA, "demo:kick");
        };

        abilities.grant(ANA, "demo:jab");
        late.join();

        assertThat(store.saved.get(ANA).granted()).contains("demo:kick");
        assertThat(store.saved.get(ANA).instances().get("demo:aura").toggled()).isFalse();
    }

    @Test
    void aCheckRefusesAUseButNeverTurningAToggleOff() {
        register(abilities);
        abilities.grant(ANA, "demo:aura");
        abilities.use(ANA, "demo:aura");
        abilities.beforeUse((player, ability) -> Optional.of("Silenced."));

        assertThat(abilities.use(ANA, "demo:aura").isSuccess()).isTrue();
        var refused = abilities.use(ANA, "demo:aura");
        assertThat(refused.error().code()).isEqualTo("Ability.Refused");
        assertThat(refused.error().description()).isEqualTo("Silenced.");
        assertThat(abilities.of(ANA).instance("demo:aura").toggled()).isFalse();
    }

    @Test
    void anAbilityHasModesADailyLimitAndALockThatScreensCanAsk() {
        abilities.register(new Ability("demo:bolt", Activation.PRESS) {
            @Override
            public List<String> modes() {
                return List.of("Single", "Chain");
            }

            @Override
            public int dailyUses() {
                return 2;
            }

            @Override
            public void onUse(PlayerId player, AbilityUse use) {
                log.add("bolt in " + mode(use.instance()));
            }
        });
        abilities.grant(ANA, "demo:bolt");
        abilities.grant(ANA, "demo:jab");

        assertThat(abilities.mode(ANA, "demo:bolt"))
                .as("the first mode until one is chosen")
                .isEqualTo("Single");
        assertThat(abilities.nextMode(ANA, "demo:bolt").value()).isEqualTo("Chain");
        assertThat(abilities.nextMode(ANA, "demo:jab").error().code()).isEqualTo("Ability.NoModes");
        abilities.use(ANA, "demo:bolt");
        assertThat(abilities.nextMode(ANA, "demo:bolt").value())
                .as("round to the first")
                .isEqualTo("Single");
        abilities.use(ANA, "demo:bolt");
        assertThat(log).containsExactly("bolt in Chain", "bolt in Single");

        assertThat(abilities.locked(ANA, "demo:bolt")).contains("Used 2 time(s) today");
        assertThat(abilities.use(ANA, "demo:bolt").error().code()).isEqualTo("Ability.DailyLimit");
        assertThat(abilities.locked(ANA, "demo:jab")).isEmpty();

        clock.advance(24 * 60 * 60 * 1000L);
        assertThat(abilities.locked(ANA, "demo:bolt")).as("a new day").isEmpty();
        assertThat(abilities.use(ANA, "demo:bolt").isSuccess()).isTrue();

        abilities.beforeUse((player, ability) ->
                ability.id().equals("demo:jab") ? Optional.of("You are silenced") : Optional.empty());
        assertThat(abilities.locked(ANA, "demo:jab")).contains("You are silenced");
    }

    @Test
    void aChargedAbilityIsTwoPressesAndTheTimeBetweenThemIsItsTier() {
        abilities.register(new Ability("demo:wave", Activation.CHARGE) {
            @Override
            public Optional<Cost> cost() {
                return Optional.of(new Cost("mana", 40));
            }

            @Override
            public Charge charge() {
                return new Charge(
                        List.of(new Charge.Tier(0, 0.25), new Charge.Tier(1, 1), new Charge.Tier(2, 2)), 0, 0);
            }

            @Override
            public void onUse(PlayerId player, AbilityUse use) {
                log.add("wave " + use.kind() + " tier " + use.tier());
            }
        });
        abilities.grant(ANA, "demo:wave");

        assertThat(abilities.use(ANA, "demo:wave").value().kind()).isEqualTo(AbilityUse.Kind.CHARGING);
        assertThat(energy.amounts.get("mana")).as("gathering costs nothing yet").isEqualTo(100.0);
        clock.advance(1500);
        assertThat(abilities.charging(ANA, "demo:wave")).contains(java.time.Duration.ofMillis(1500));
        AbilityUse released = abilities.use(ANA, "demo:wave").value();
        assertThat(released.kind()).isEqualTo(AbilityUse.Kind.RELEASED);
        assertThat(released.tier()).isEqualTo(1);
        assertThat(energy.amounts.get("mana")).isEqualTo(60.0);
        assertThat(abilities.charging(ANA, "demo:wave")).isEmpty();

        abilities.use(ANA, "demo:wave");
        clock.advance(5000);
        assertThat(abilities.use(ANA, "demo:wave").error().code())
                .as("the top tier costs twice 40, and 60 is left")
                .isEqualTo("Ability.NotEnoughEnergy");
        assertThat(log).containsExactly("wave CHARGING tier 0", "wave RELEASED tier 1", "wave CHARGING tier 0");

        // A timing window: let go between one and two seconds, or lose it.
        abilities.register(new Ability("demo:draw", Activation.CHARGE) {
            @Override
            public Charge charge() {
                return new Charge(List.of(new Charge.Tier(0, 1)), 1, 2);
            }
        });
        abilities.grant(ANA, "demo:draw");
        abilities.use(ANA, "demo:draw");
        clock.advance(500);
        assertThat(abilities.use(ANA, "demo:draw").error().code()).isEqualTo("Ability.ChargeTooShort");
        abilities.use(ANA, "demo:draw");
        clock.advance(2500);
        assertThat(abilities.use(ANA, "demo:draw").error().code()).isEqualTo("Ability.ChargeLost");
        abilities.use(ANA, "demo:draw");
        clock.advance(1500);
        assertThat(abilities.use(ANA, "demo:draw").isSuccess()).isTrue();
    }

    @Test
    void aPlayerUsesOnlyAbilitiesTheyWereGranted() {
        assertThat(abilities.use(ANA, "demo:jab").error().code()).isEqualTo("Ability.NotOwned");
        assertThat(abilities.grant(ANA, "demo:nope").error().code()).isEqualTo("Ability.Unknown");

        abilities.grant(ANA, "demo:jab");

        assertThat(abilities.use(ANA, "demo:jab").isSuccess()).isTrue();
        assertThat(abilities.use(BO, "demo:jab").isSuccess()).isFalse();
        assertThat(log).containsExactly("demo:jab PRESSED");
    }

    @Test
    void aUseSpendsTheCostAndARefusedUseSpendsNothing() {
        abilities.grant(ANA, "demo:kick");
        energy.amounts.put("mana", 50.0);

        assertThat(abilities.use(ANA, "demo:kick").isSuccess()).isTrue();
        assertThat(abilities.use(ANA, "demo:kick").error().code()).isEqualTo("Ability.NotEnoughEnergy");

        assertThat(energy.amounts.get("mana")).isEqualTo(20.0);
        assertThat(log).containsExactly("demo:kick PRESSED");
    }

    @Test
    void aChargeThatIsRefusedGivesNoAbility() {
        abilities.grant(ANA, "demo:kick");
        energy.amounts.put("mana", 50.0);
        energy.refuses = true;

        assertThat(abilities.use(ANA, "demo:kick").error().code()).isEqualTo("Ability.NotEnoughEnergy");
        assertThat(log).isEmpty();
    }

    @Test
    void aCompletedComboRunsItsResultAfterTheLastStepsOwnUse() {
        abilities.grant(ANA, "demo:jab");
        abilities.grant(ANA, "demo:kick");

        abilities.use(ANA, "demo:jab");
        clock.advance(200);
        abilities.use(ANA, "demo:jab");
        clock.advance(200);
        abilities.use(ANA, "demo:kick");
        clock.advance(200);
        abilities.use(ANA, "demo:kick");

        assertThat(log)
                .containsExactly(
                        "demo:jab PRESSED",
                        "demo:jab PRESSED",
                        "demo:kick PRESSED",
                        "demo:uppercut COMBO",
                        "demo:kick PRESSED");
    }

    private final List<net.ofatech.helixcore.application.Purchase.Paid> unsettled = new ArrayList<>();
    private final List<String> combos = new ArrayList<>();

    // demo:call is paid and its price settled later by the test; the combo is first, then second.
    private void comboWithAPaidCall(String first, String second) {
        abilities.register(new net.ofatech.helixcore.api.kit.ScriptedAbility(
                (net.ofatech.helixcore.api.ActionsApi) java.lang.reflect.Proxy.newProxyInstance(
                        AbilityServiceTest.class.getClassLoader(),
                        new Class<?>[] {net.ofatech.helixcore.api.ActionsApi.class},
                        (proxy, method, args) -> {
                            var paid = net.ofatech.helixcore.application.Purchase.take();
                            if (paid != null) {
                                paid.defer();
                                unsettled.add(paid);
                            }
                            return null;
                        }),
                new net.ofatech.helixcore.api.kit.ScriptedAbility.Spec("demo:call", Activation.PRESS)
                        .cost(new Cost("mana", 1))));
        abilities.register(
                new Combo("demo:pair", List.of(ComboStep.of(first, GAP), ComboStep.of(second, GAP)), "demo:uppercut"));
        abilities.grant(ANA, "demo:call");
        abilities.grant(ANA, "demo:jab");
        abilities.onSignal((player, signal) -> {
            if (signal.startsWith("combo:")) {
                combos.add(signal);
            }
        });
    }

    @Test
    void aRefundedPressDoesNotCountTowardsAComboHoweverOftenItIsRepeated() {
        comboWithAPaidCall("demo:call", "demo:call");

        for (int press = 0; press < 5; press++) {
            abilities.use(ANA, "demo:call");
            unsettled.removeLast().giveBack();
            clock.advance(100);
        }
        abilities.use(ANA, "demo:call");
        abilities.use(ANA, "demo:call");
        unsettled.removeFirst().giveBack();
        unsettled.removeFirst().stands();

        assertThat(combos).isEmpty();
    }

    @Test
    void aPaidPressDoesNotPairWithARefundedOne() {
        comboWithAPaidCall("demo:call", "demo:call");

        abilities.use(ANA, "demo:call");
        unsettled.removeLast().giveBack();
        abilities.use(ANA, "demo:call");
        unsettled.removeLast().stands();

        assertThat(combos).isEmpty();
    }

    @Test
    void aComboWaitsForThePriceOfItsLastStepAndKeepsTheEarlierOnesWhenItIsRefunded() {
        comboWithAPaidCall("demo:jab", "demo:call");

        abilities.use(ANA, "demo:jab");
        abilities.use(ANA, "demo:call");
        assertThat(combos).as("not settled").isEmpty();
        unsettled.removeLast().giveBack();
        abilities.use(ANA, "demo:call");
        unsettled.removeLast().stands();

        assertThat(combos).containsExactly("combo:demo:pair");
    }

    @Test
    void aComboWaitsForAnEarlierStepsPriceToo() {
        comboWithAPaidCall("demo:call", "demo:jab");

        abilities.use(ANA, "demo:call");
        abilities.use(ANA, "demo:jab");
        assertThat(combos).as("not settled").isEmpty();
        clock.advance(60_000);
        unsettled.removeLast().stands();
        assertThat(combos).as("a late answer costs the player no time").containsExactly("combo:demo:pair");

        abilities.use(ANA, "demo:call");
        abilities.use(ANA, "demo:jab");
        unsettled.removeLast().giveBack();
        assertThat(combos).hasSize(1);
    }

    @Test
    void aRefusedStepDoesNotCompleteACombo() {
        abilities.grant(ANA, "demo:jab");
        abilities.use(ANA, "demo:jab");
        abilities.use(ANA, "demo:jab");
        abilities.grant(ANA, "demo:kick");
        energy.amounts.put("mana", 0.0);

        abilities.use(ANA, "demo:kick");
        energy.amounts.put("mana", 100.0);
        abilities.use(ANA, "demo:kick");

        assertThat(log).containsExactly("demo:jab PRESSED", "demo:jab PRESSED", "demo:kick PRESSED");
    }

    @Test
    void slotsRunTheAbilityAPlayerPutInThem() {
        abilities.grant(ANA, "demo:aura");

        assertThat(abilities.useSlot(ANA, 1).error().code()).isEqualTo("Ability.EmptySlot");
        assertThat(abilities.setSlot(ANA, 1, "demo:jab").error().code()).isEqualTo("Ability.NotOwned");
        assertThat(abilities.setSlot(ANA, 9, "demo:aura").error().code()).isEqualTo("Ability.NoSuchSlot");
        assertThat(abilities.setSlot(ANA, 1, "demo:aura").isSuccess()).isTrue();

        abilities.useSlot(ANA, 1);
        abilities.useSlot(ANA, 1);

        assertThat(log).containsExactly("demo:aura TOGGLED_ON", "demo:aura TOGGLED_OFF");
    }

    @Test
    void revokingAnAbilityEmptiesItsSlotAndTurnsItsToggleOff() {
        abilities.grant(ANA, "demo:aura");
        abilities.setSlot(ANA, 2, "demo:aura");
        abilities.use(ANA, "demo:aura");

        abilities.revoke(ANA, "demo:aura");

        assertThat(abilities.useSlot(ANA, 2).error().code()).isEqualTo("Ability.EmptySlot");
        assertThat(abilities.of(ANA).granted()).isEmpty();
        assertThat(log).containsExactly("demo:aura TOGGLED_ON", "demo:aura TOGGLED_OFF");
    }

    @Test
    void stateSurvivesARestartAndAPlayerLeaving() {
        abilities.grant(ANA, "demo:kick");
        abilities.setSlot(ANA, 3, "demo:kick");
        abilities.use(ANA, "demo:kick");
        abilities.forget(ANA);

        abilities = new AbilityService(TestTables.fresh(), store, energy, clock);
        register(abilities);

        assertThat(abilities.of(ANA).granted()).containsExactly("demo:kick");
        assertThat(abilities.of(ANA).instances().get("demo:kick").mastery()).isZero();
        assertThat(abilities.useSlot(ANA, 3).isSuccess()).isTrue();
    }

    // A world thread that wants the player's abilities while the charge waits for it.
    private void elsewhere(Runnable work) {
        try {
            java.util.concurrent.CompletableFuture.runAsync(work, task -> new Thread(task).start())
                    .get(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("waited for, or failed, on another thread", e);
        }
    }

    private void kickGranted() {
        abilities.grant(ANA, "demo:kick");
    }

    @Test
    void nothingIsLockedWhileAChargeWaitsForTheWorld() {
        kickGranted();
        energy.during = () -> elsewhere(() -> abilities.of(ANA));

        assertThat(abilities.use(ANA, "demo:kick").isSuccess()).isTrue();
        assertThat(energy.asked).as("the charge itself decides").isZero();
    }

    @Test
    void aPlayerWhoLeftWhileTheChecksRanDoesNotUseTheAbilityFromTheOldSession() {
        abilities.grant(ANA, "demo:jab");
        abilities.beforeUse((player, ability) -> {
            abilities.forget(ANA);
            return Optional.empty();
        });

        assertThat(abilities.use(ANA, "demo:jab").error().code()).isEqualTo("Ability.Interrupted");

        assertThat(store.load(ANA).instance("demo:jab").mastery()).isZero();
    }

    @Test
    void aPlayerWhoLeftWhileTheModesWereAskedIsNotChangedFromTheOldSession() {
        abilities.register("demo", 0, new Ability("demo:stance", Activation.PRESS) {
            @Override
            public List<String> modes() {
                abilities.forget(ANA);
                return List.of("low", "high");
            }
        });
        abilities.grant(ANA, "demo:stance");

        assertThat(abilities.nextMode(ANA, "demo:stance").error().code()).isEqualTo("Ability.Interrupted");

        assertThat(store.load(ANA).instance("demo:stance").mode()).isEmpty();
    }

    @Test
    void aPressWhileAChargeWaitsIsNeitherChargedNorUsed() {
        kickGranted();
        abilities.grant(ANA, "demo:jab");
        List<String> refused = new ArrayList<>();
        energy.during = () -> elsewhere(() -> {
            refused.add(abilities.use(ANA, "demo:kick").error().code());
            refused.add(abilities.use(ANA, "demo:jab").error().code());
        });

        assertThat(abilities.use(ANA, "demo:kick").isSuccess()).isTrue();

        assertThat(refused).containsExactly("Ability.Busy", "Ability.Busy");
        assertThat(energy.amounts.get("mana")).isEqualTo(70.0);
        assertThat(log).containsExactly("demo:kick PRESSED");
        assertThat(abilities.use(ANA, "demo:jab").isSuccess()).isTrue();
    }

    @Test
    void anAbilityLostWhileItsChargeWaitedGivesTheEnergyBackAndSaysSo() {
        kickGranted();
        List<String> told = new ArrayList<>();
        abilities.log(told::add);
        energy.during = () -> elsewhere(() -> abilities.revoke(ANA, "demo:kick"));

        assertThat(abilities.use(ANA, "demo:kick").error().code()).isEqualTo("Ability.Interrupted");

        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);
        assertThat(log).isEmpty();
        assertThat(told).singleElement().asString().contains("30.0 mana", "given back", "demo:kick");
    }

    @Test
    void aPlayerWhoLeftWhileTheChargeWaitedIsNotGivenTheAbility() {
        kickGranted();
        List<String> told = new ArrayList<>();
        abilities.log(told::add);
        energy.during = () -> {
            abilities.forget(ANA);
            // Gone, so nothing can be given back.
            energy.during = () -> energy.refuses = true;
        };

        assertThat(abilities.use(ANA, "demo:kick").error().code()).isEqualTo("Ability.Interrupted");

        assertThat(log).isEmpty();
        assertThat(store.load(ANA).instance("demo:kick").mastery()).isZero();
        assertThat(told).singleElement().asString().contains("could not be given back");
    }

    @Test
    void aChargeThatFailsOrIsRefusedLeavesThePlayerFreeToPressAgain() {
        kickGranted();
        energy.during = () -> {
            throw new IllegalStateException("the world broke");
        };
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> abilities.use(ANA, "demo:kick"))
                .hasMessage("the world broke");
        energy.refuses = true;
        assertThat(abilities.use(ANA, "demo:kick").error().code()).isEqualTo("Ability.NotEnoughEnergy");
        energy.refuses = false;

        assertThat(abilities.use(ANA, "demo:kick").isSuccess()).isTrue();
    }

    @Test
    void whatChangedWhileTheChargeWaitedIsKept() {
        abilities.register(new Ability("demo:beam", Activation.PRESS) {
            @Override
            public Optional<Cost> cost() {
                return Optional.of(new Cost("mana", 10));
            }

            @Override
            public List<String> modes() {
                return List.of("Single", "Chain");
            }

            @Override
            public void onUse(PlayerId player, AbilityUse use) {}
        });
        abilities.grant(ANA, "demo:beam");
        energy.during = () -> elsewhere(() -> abilities.nextMode(ANA, "demo:beam"));

        assertThat(abilities.use(ANA, "demo:beam").isSuccess()).isTrue();

        assertThat(abilities.mode(ANA, "demo:beam")).isEqualTo("Chain");
    }

    @Test
    void itemsThatCannotBeTakenRefuseTheUseAndGiveTheEnergyBack() {
        abilities.inventory(net.ofatech.helixcore.application.SlippedItems.bag());
        java.util.List<String> ran = new java.util.ArrayList<>();
        abilities.register(new Ability("demo:offering", Activation.PRESS) {
            @Override
            public Optional<net.ofatech.helixcore.domain.model.ability.Cost> cost() {
                return Optional.of(new net.ofatech.helixcore.domain.model.ability.Cost("mana", 5));
            }

            @Override
            public List<net.ofatech.helixcore.domain.model.ability.ItemCost> items() {
                return List.of(new net.ofatech.helixcore.domain.model.ability.ItemCost("bone", 1));
            }

            @Override
            public void onUse(PlayerId player, net.ofatech.helixcore.domain.model.ability.AbilityUse use) {
                ran.add("ran");
            }
        });
        abilities.grant(ANA, "demo:offering");
        energy.amounts.put("mana", 8.0);

        assertThat(abilities.use(ANA, "demo:offering").error().code()).isEqualTo("Ability.MissingItems");
        assertThat(energy.amounts.get("mana")).isEqualTo(8.0);
        assertThat(ran).isEmpty();
    }

    private Ability offering(Runnable onUse) {
        return new Ability("demo:offering", Activation.PRESS) {
            @Override
            public Optional<net.ofatech.helixcore.domain.model.ability.Cost> cost() {
                return Optional.of(new net.ofatech.helixcore.domain.model.ability.Cost("mana", 5));
            }

            @Override
            public List<net.ofatech.helixcore.domain.model.ability.ItemCost> items() {
                return List.of(new net.ofatech.helixcore.domain.model.ability.ItemCost("bone", 1));
            }

            @Override
            public void onUse(PlayerId player, net.ofatech.helixcore.domain.model.ability.AbilityUse use) {
                onUse.run();
            }
        };
    }

    /** A bag whose takes and gives are what the test says. */
    private static net.ofatech.helixcore.domain.ports.PlayerItems bag(
            java.util.function.BooleanSupplier take, List<String> given) {
        return (net.ofatech.helixcore.domain.ports.PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                AbilityServiceTest.class.getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.domain.ports.PlayerItems.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "takeAll" -> take.getAsBoolean();
                    case "giveAll" -> {
                        given.add(args[1].toString());
                        yield List.of();
                    }
                    case "count" -> 99;
                    default -> method.getReturnType() == boolean.class ? false : Optional.empty();
                });
    }

    @Test
    void energyGoesBackWhenTheItemsCannotEvenBeAskedFor() {
        abilities.inventory(bag(
                () -> {
                    throw new IllegalStateException("the bag broke");
                },
                new ArrayList<>()));
        abilities.register(offering(() -> {}));
        abilities.grant(ANA, "demo:offering");
        energy.amounts.put("mana", 8.0);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> abilities.use(ANA, "demo:offering"))
                .hasMessage("the bag broke");

        assertThat(energy.amounts.get("mana")).isEqualTo(8.0);
    }

    @Test
    void itemsGoBackAndTheLossIsLoggedWhenTheRefundThrows() {
        List<String> given = new ArrayList<>();
        List<String> told = new ArrayList<>();
        abilities.log(told::add);
        abilities.inventory(bag(() -> true, given));
        abilities.register(offering(() -> {}));
        abilities.grant(ANA, "demo:offering");
        energy.amounts.put("mana", 8.0);
        energy.during = () -> {
            abilities.revoke(ANA, "demo:offering");
            energy.during = () -> {
                throw new IllegalStateException("the world broke");
            };
        };

        assertThat(abilities.use(ANA, "demo:offering").error().code()).isEqualTo("Ability.Interrupted");

        assertThat(given).singleElement().asString().contains("bone");
        assertThat(told).singleElement().asString().contains("could not be given back", "the world broke");

        abilities.grant(ANA, "demo:offering");
        energy.amounts.put("mana", 8.0);
        assertThat(abilities.use(ANA, "demo:offering").isSuccess())
                .as("a press after an interrupted one")
                .isTrue();
    }

    @Test
    void aListenerThatThrowsCostsNoOtherListenerAndNotTheAbility() {
        List<String> heard = new ArrayList<>();
        abilities.grant(ANA, "demo:jab");
        abilities.onChange(player -> {
            throw new IllegalStateException("a broken screen");
        });
        abilities.onChange(player -> heard.add("changed"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> abilities.use(ANA, "demo:jab"))
                .hasMessage("a broken screen");

        assertThat(heard).containsExactly("changed");
        assertThat(log).containsExactly("demo:jab PRESSED");
    }

    @Test
    void whatWasPaidForNothingGoesBackAlsoWhenAListenerThrows() {
        abilities.inventory(bag(() -> false, new ArrayList<>()));
        abilities.register(offering(() -> {}));
        abilities.grant(ANA, "demo:offering");
        energy.amounts.put("mana", 8.0);
        abilities.onChange(player -> {
            throw new IllegalStateException("a broken screen");
        });

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> abilities.use(ANA, "demo:offering"))
                .hasMessage("a broken screen");

        assertThat(energy.amounts.get("mana")).isEqualTo(8.0);
    }

    @Test
    void anAbilityThatThrowsKeepsItsCostAndEndsThePress() {
        List<String> told = new ArrayList<>();
        abilities.log(told::add);
        abilities.inventory(bag(() -> true, new ArrayList<>()));
        abilities.register(offering(() -> {
            throw new IllegalStateException("the addon broke");
        }));
        abilities.grant(ANA, "demo:offering");
        energy.amounts.put("mana", 20.0);

        assertThat(abilities.use(ANA, "demo:offering").isSuccess()).isTrue();

        assertThat(energy.amounts.get("mana")).isEqualTo(15.0);
        assertThat(told).singleElement().asString().contains("demo:offering", "the addon broke");
    }

    private static final class FakeEnergy implements Energy {

        final Map<String, Double> amounts = new HashMap<>();

        @Override
        public double available(PlayerId player, String resource) {
            asked++;
            return amounts.getOrDefault(resource, 0.0);
        }

        final List<String> locked = new ArrayList<>();
        boolean refuses;
        int asked;
        // What happens elsewhere while the next charge waits for the player's world.
        Runnable during;

        @Override
        public boolean spend(PlayerId player, String resource, double amount) {
            net.ofatech.helixcore.application.Locks.note(locked, "spend");
            Runnable meanwhile = during;
            during = null;
            if (meanwhile != null) {
                meanwhile.run();
            }
            if (refuses || (amount > 0 && amounts.getOrDefault(resource, 0.0) < amount)) {
                return false;
            }
            amounts.merge(resource, -amount, Double::sum);
            return true;
        }
    }

    private static final class MemoryStore implements AbilityStore {

        final Map<PlayerId, PlayerAbilities> saved = new HashMap<>();

        @Override
        public PlayerAbilities load(PlayerId player) {
            return saved.getOrDefault(player, PlayerAbilities.EMPTY);
        }

        // Runs once, inside the next save: the saving player's session is locked there.
        Runnable during;

        @Override
        public void save(PlayerId player, PlayerAbilities abilities) {
            saved.put(player, abilities);
            Runnable now = during;
            during = null;
            if (now != null) {
                now.run();
            }
        }
    }

    private static final class TestClock extends Clock {

        private Instant now = Instant.parse("2026-11-28T12:00:00Z");

        void advance(long millis) {
            now = now.plusMillis(millis);
        }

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
    }

    @Test
    void anAbilityThatCostsItemsTakesAllOrNoneAndAScrollIsUsedUpByReadingIt() {
        java.util.Map<String, Integer> bag = new java.util.HashMap<>();
        String[] held = {""};
        abilities.inventory(new net.ofatech.helixcore.domain.ports.PlayerItems() {
            @Override
            public boolean takeAll(
                    PlayerId player, java.util.List<net.ofatech.helixcore.domain.model.ability.ItemCost> items) {
                return items.stream().allMatch(item -> count(player, item.itemId()) >= item.count())
                        && items.stream().allMatch(item -> take(player, item.itemId(), item.count()));
            }

            @Override
            public java.util.Set<String> worn(PlayerId player) {
                return java.util.Set.of();
            }

            @Override
            public Optional<String> held(PlayerId player) {
                return held[0].isEmpty() ? Optional.empty() : Optional.of(held[0]);
            }

            @Override
            public Optional<Stored> takeHeld(PlayerId player) {
                return Optional.empty();
            }

            @Override
            public Optional<String> bag(PlayerId player, int slot) {
                return Optional.empty();
            }

            @Override
            public Optional<Stored> takeBag(PlayerId player, int slot) {
                return Optional.empty();
            }

            @Override
            public boolean give(PlayerId player, Stored item) {
                return false;
            }

            @Override
            public int count(PlayerId player, String itemId) {
                return bag.getOrDefault(itemId, 0);
            }

            @Override
            public boolean take(PlayerId player, String itemId, int count) {
                if (bag.getOrDefault(itemId, 0) < count) {
                    return false;
                }
                bag.merge(itemId, -count, Integer::sum);
                return true;
            }
        });
        abilities.register(new Ability("demo:ritual", Activation.PRESS) {
            @Override
            public List<net.ofatech.helixcore.domain.model.ability.ItemCost> items() {
                return List.of(
                        new net.ofatech.helixcore.domain.model.ability.ItemCost("bone", 2),
                        new net.ofatech.helixcore.domain.model.ability.ItemCost("ash", 1));
            }
        });
        abilities.grant(ANA, "demo:ritual");

        bag.put("bone", 2);
        assertThat(abilities.use(ANA, "demo:ritual").error().code()).isEqualTo("Ability.MissingItems");
        assertThat(bag.get("bone")).as("none taken when not all are there").isEqualTo(2);
        bag.put("ash", 1);
        assertThat(abilities.use(ANA, "demo:ritual").isSuccess()).isTrue();
        assertThat(bag).containsEntry("bone", 0).containsEntry("ash", 0);

        abilities.scroll("Scroll_Of_Jab", "demo:jab");
        assertThat(abilities.read(BO).error().code()).isEqualTo("Scrolls.None");
        held[0] = "scroll_of_jab";
        bag.put("scroll_of_jab", 1);
        log.clear();
        assertThat(abilities.read(BO).value().id())
                .as("Bo never had the ability")
                .isEqualTo("demo:jab");
        assertThat(log).containsExactly("demo:jab PRESSED");
        assertThat(bag.get("scroll_of_jab")).as("used up").isZero();
        assertThat(abilities.read(BO).error().code()).as("no second reading").isEqualTo("Scrolls.None");
    }

    @Test
    void turningAToggleOffTakesNoItemsAlsoWhenItCameOnMeanwhile() {
        List<String> taken = new ArrayList<>();
        Runnable[] meanwhile = {() -> {}};
        abilities.inventory((net.ofatech.helixcore.domain.ports.PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                AbilityServiceTest.class.getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.domain.ports.PlayerItems.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "takeAll" -> taken.add(args[1].toString());
                    case "count" -> {
                        Runnable now = meanwhile[0];
                        meanwhile[0] = () -> {};
                        now.run();
                        yield 99;
                    }
                    default -> method.getReturnType() == boolean.class ? false : Optional.empty();
                }));
        abilities.register(new Ability("demo:cloak", Activation.TOGGLE) {
            @Override
            public List<net.ofatech.helixcore.domain.model.ability.ItemCost> items() {
                return List.of(new net.ofatech.helixcore.domain.model.ability.ItemCost("bone", 1));
            }
        });
        abilities.grant(ANA, "demo:cloak");
        meanwhile[0] = () -> abilities.use(ANA, "demo:cloak");

        assertThat(abilities.use(ANA, "demo:cloak").value().kind())
                .isEqualTo(net.ofatech.helixcore.domain.model.ability.AbilityUse.Kind.TOGGLED_OFF);
        assertThat(taken).as("only for switching it on").hasSize(1);
    }

    // Stands for the actions of a paid summon that was refused: they give the price back.
    private net.ofatech.helixcore.api.ActionsApi refusing(Runnable first) {
        return (net.ofatech.helixcore.api.ActionsApi) java.lang.reflect.Proxy.newProxyInstance(
                AbilityServiceTest.class.getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.api.ActionsApi.class},
                (proxy, method, args) -> {
                    var paid = net.ofatech.helixcore.application.Purchase.take();
                    if (paid != null) {
                        first.run();
                        paid.giveBack();
                    }
                    return null;
                });
    }

    private void summoner(String id, Activation activation, Runnable first) {
        abilities.register(new net.ofatech.helixcore.api.kit.ScriptedAbility(
                refusing(first),
                new net.ofatech.helixcore.api.kit.ScriptedAbility.Spec(id, activation)
                        .cost(new Cost("mana", 30))
                        .cooldown(Duration.ofSeconds(10))));
        abilities.grant(ANA, id);
    }

    @Test
    void aPaidUseThatDidNothingIsGivenBackWithItsCooldown() {
        summoner("demo:call", Activation.PRESS, () -> {});
        var before = abilities.of(ANA).instance("demo:call");
        abilities.log(log::add);

        assertThat(abilities.use(ANA, "demo:call").isSuccess()).isTrue();

        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);
        assertThat(abilities.of(ANA).instance("demo:call")).isEqualTo(before);
        assertThat(log).anyMatch(line -> line.contains("given back"));
    }

    @Test
    void aToggleThatSummonedNothingIsOffAgain() {
        summoner("demo:pet", Activation.TOGGLE, () -> {});

        abilities.use(ANA, "demo:pet");

        assertThat(abilities.of(ANA).instance("demo:pet").toggled()).isFalse();
        assertThat(energy.amounts.get("mana")).isEqualTo(100.0);
    }

    @Test
    void whatChangedSinceTheUseIsNotTakenBack() {
        summoner("demo:call", Activation.PRESS, () -> {
            clock.advance(20_000);
            abilities.use(ANA, "demo:kick");
            abilities.revoke(ANA, "demo:call");
        });
        abilities.grant(ANA, "demo:kick");

        abilities.use(ANA, "demo:call");
        assertThat(abilities.use(ANA, "demo:call").error().code())
                .as("revoked meanwhile, and the refund does not bring it back")
                .isEqualTo("Ability.NotOwned");
        assertThat(energy.amounts.get("mana")).as("only the kick is paid").isEqualTo(70.0);
    }

    @Test
    void aCooldownOrToggleSomethingElseChangedIsLeftAsItIs() {
        var changed = new net.ofatech.helixcore.domain.model.ability.AbilityInstance[1];
        summoner("demo:pet", Activation.TOGGLE, () -> {
            abilities.use(ANA, "demo:pet");
            changed[0] = abilities.of(ANA).instance("demo:pet");
        });

        abilities.use(ANA, "demo:pet");

        assertThat(abilities.of(ANA).instance("demo:pet")).isEqualTo(changed[0]);
        assertThat(energy.amounts.get("mana")).as("the price still goes back").isEqualTo(100.0);
    }

    @Test
    void anAbilityAModWroteItselfKeepsItsPrice() {
        abilities.register(new Ability("demo:own", Activation.PRESS) {
            @Override
            public Optional<Cost> cost() {
                return Optional.of(new Cost("mana", 30));
            }

            @Override
            public void onUse(PlayerId player, AbilityUse use) {
                assertThat(net.ofatech.helixcore.application.Purchase.take()).isNull();
            }
        });
        abilities.grant(ANA, "demo:own");

        abilities.use(ANA, "demo:own");

        assertThat(energy.amounts.get("mana")).isEqualTo(70.0);
    }

    @Test
    void aScrollThatSummonedNothingIsGivenBack() {
        List<String> given = new ArrayList<>();
        abilities.inventory((net.ofatech.helixcore.domain.ports.PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                AbilityServiceTest.class.getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.domain.ports.PlayerItems.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "held" -> Optional.of("scroll_of_call");
                    case "take" -> true;
                    case "giveAll" -> {
                        given.add(args[1].toString());
                        yield List.of();
                    }
                    default -> method.getReturnType() == boolean.class ? false : Optional.empty();
                }));
        summoner("demo:call", Activation.PRESS, () -> {});
        abilities.scroll("Scroll_Of_Call", "demo:call");

        assertThat(abilities.read(ANA).isSuccess()).isTrue();

        assertThat(given).singleElement().asString().contains("scroll_of_call", "1");
    }

    @Test
    void aRefundedUseAndScrollAreNeverCounted() {
        List<String> counted = new ArrayList<>();
        abilities.onSignal((player, signal) -> counted.add(signal));
        abilities.inventory((net.ofatech.helixcore.domain.ports.PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                AbilityServiceTest.class.getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.domain.ports.PlayerItems.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "held" -> Optional.of("scroll_of_call");
                    case "take" -> true;
                    case "giveAll" -> List.of();
                    default -> method.getReturnType() == boolean.class ? false : Optional.empty();
                }));
        summoner("demo:call", Activation.PRESS, () -> {});
        abilities.scroll("Scroll_Of_Call", "demo:call");

        abilities.use(ANA, "demo:call");
        abilities.read(ANA);

        assertThat(counted).isEmpty();
    }

    @Test
    void aRefreshEndsTheCooldownAndTheDailyCount() {
        abilities.register(new Ability("demo:once", Activation.PRESS) {
            @Override
            public Duration cooldown(net.ofatech.helixcore.domain.model.ability.AbilityInstance instance) {
                return Duration.ofHours(1);
            }

            @Override
            public int dailyUses() {
                return 1;
            }

            @Override
            public void onUse(PlayerId player, AbilityUse use) {}
        });
        abilities.grant(ANA, "demo:once");
        assertThat(abilities.use(ANA, "demo:once").isSuccess()).isTrue();
        assertThat(abilities.use(ANA, "demo:once").isSuccess()).isFalse();

        abilities.refresh(ANA);

        assertThat(abilities.use(ANA, "demo:once").isSuccess()).isTrue();
        assertThat(abilities.use(ANA, "demo:once").isSuccess()).isFalse();
    }

    @Test
    void aScrollOfALoadedPackIsReadAndUsedUp() {
        List<String> taken = new ArrayList<>();
        abilities.inventory((net.ofatech.helixcore.domain.ports.PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                AbilityServiceTest.class.getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.domain.ports.PlayerItems.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "held" -> Optional.of("Scroll_Of_Aura");
                    case "take" -> taken.add(args[1] + " " + args[2]);
                    default -> method.getReturnType() == boolean.class ? false : Optional.empty();
                }));
        register(abilities);
        var packs = new net.ofatech.helixcore.infrastructure.persistence.JsonPacks(
                (net.ofatech.helixcore.api.HelixCoreApi) java.lang.reflect.Proxy.newProxyInstance(
                        AbilityServiceTest.class.getClassLoader(),
                        new Class<?>[] {net.ofatech.helixcore.api.HelixCoreApi.class},
                        (proxy, method, args) -> null));
        packs.scrolls(abilities::scroll);
        var resets = new java.util.ArrayList<String>();
        packs.raceResets(resets::add);
        assertThat(packs.load("resets.json", """
                {"raceResets": [{"item": "Scroll_Of_Rebirth"}]}""")).isEmpty();
        assertThat(resets).containsExactly("Scroll_Of_Rebirth");

        assertThat(packs.load("scrolls.json", """
                {"scrolls": [{"item": "Scroll_Of_Aura", "ability": "demo:aura"}]}""")).isEmpty();

        assertThat(abilities.read(ANA).isSuccess()).isTrue();
        assertThat(taken).containsExactly("Scroll_Of_Aura 1");
    }

    @Test
    void aHasteTraitShortensTheCooldownsOfItsCategoryByNineTenthsAtMost() {
        abilities.register(new net.ofatech.helixcore.domain.model.ability.Ability("demo:gust", Activation.PRESS) {
            @Override
            public void onUse(PlayerId player, AbilityUse use) {}

            @Override
            public String category() {
                return "Storm";
            }

            @Override
            public Duration cooldown(net.ofatech.helixcore.domain.model.ability.AbilityInstance instance) {
                return Duration.ofSeconds(10);
            }
        });
        abilities.grant(ANA, "demo:gust");
        double[] haste = {0.5};
        abilities.traits((player, trait) -> trait.equals("helixcore:haste:storm") ? haste[0] : 0);

        assertThat(abilities.use(ANA, "demo:gust").isSuccess()).isTrue();
        clock.advance(4000);
        assertThat(abilities.use(ANA, "demo:gust").isSuccess()).isFalse();
        clock.advance(1000);
        haste[0] = 5;
        assertThat(abilities.use(ANA, "demo:gust").isSuccess()).isTrue();
        clock.advance(500);
        assertThat(abilities.use(ANA, "demo:gust").isSuccess()).isFalse();
        clock.advance(500);
        assertThat(abilities.use(ANA, "demo:gust").isSuccess()).isTrue();
    }

    @Test
    void theRightWordsUseTheAbility() {
        abilities.register(new net.ofatech.helixcore.domain.model.ability.Ability("demo:fireball", Activation.PRESS) {
            @Override
            public void onUse(PlayerId player, AbilityUse use) {
                log.add("fireball " + use.kind());
            }

            @Override
            public String incantation() {
                return "Ignis, burn!";
            }
        });
        abilities.grant(ANA, "demo:fireball");

        assertThat(abilities.say(ANA, "  ignis   BURN "))
                .hasValueSatisfying(used -> assertThat(used.isSuccess()).isTrue());
        assertThat(log).containsExactly("fireball PRESSED");
    }

    @Test
    void upperAndLowerCaseAreTheSameInAnId() {
        abilities.register(new Logged("Demo:JAB", Activation.TOGGLE, null));

        assertThat(abilities.find("demo:jab"))
                .hasValueSatisfying(found -> assertThat(found.activation()).isEqualTo(Activation.TOGGLE));
    }

    @Test
    void telekinesisGrabsWhenSwitchedOnAndThrowsWhenSwitchedOff() {
        List<String> moves = new ArrayList<>();
        boolean[] catches = {true};
        net.ofatech.helixcore.api.MovementApi movement =
                (net.ofatech.helixcore.api.MovementApi) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {net.ofatech.helixcore.api.MovementApi.class},
                        (proxy, method, args) -> {
                            moves.add(method.getName()
                                    + java.util.Arrays.toString(args).replace(ANA.toString(), "Ana"));
                            return method.getReturnType() == boolean.class ? catches[0] : null;
                        });
        abilities.register(new net.ofatech.helixcore.api.kit.TelekinesisAbility("demo:mind", movement, 20, 4, 25)
                .switchingOffWith(abilities));
        abilities.grant(ANA, "demo:mind");

        abilities.use(ANA, "demo:mind");
        abilities.use(ANA, "demo:mind");
        assertThat(moves).containsExactly("grab[Ana, 20.0, 4.0]", "hurl[Ana, 25.0]");

        // Nothing caught: it goes back off, so the next press grabs again and nothing is thrown.
        moves.clear();
        catches[0] = false;
        abilities.use(ANA, "demo:mind");
        abilities.use(ANA, "demo:mind");
        assertThat(moves).filteredOn(move -> move.startsWith("grab")).hasSize(2);
    }
}
