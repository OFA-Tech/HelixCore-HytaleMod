package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.ChoicesApi;
import net.ofatech.helixcore.api.EnergiesApi;
import net.ofatech.helixcore.api.FormsApi;
import net.ofatech.helixcore.api.LevelsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Action.Target;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import org.junit.jupiter.api.Test;

class ActionServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    /** Every call made on a service, as its method name followed by its arguments after the player. */
    private final List<String> calls = new ArrayList<>();

    private final List<String> problems = new ArrayList<>();
    private Instant now = Instant.parse("2026-11-29T12:00:00Z");

    @SuppressWarnings("unchecked")
    private <T> T recorder(Class<T> type) {
        return (T) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            calls.add(method.getName() + " " + List.of(args).subList(1, args.length));
            return null;
        });
    }

    private final ActionService actions = new ActionService(
            (player, action) -> {
                if (action instanceof Action.Sound) {
                    throw new IllegalArgumentException("no such sound");
                }
                calls.add("world " + action);
            },
            recorder(PowersApi.class),
            recorder(EnergiesApi.class),
            recorder(FormsApi.class),
            recorder(ProgressApi.class),
            recorder(LevelsApi.class),
            recorder(ChoicesApi.class),
            recorder(net.ofatech.helixcore.api.SummonsApi.class),
            (message, error) -> problems.add(error.getMessage()),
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
            });

    @Test
    void eachActionGoesToWhoDoesItAndOneThatFailsDoesNotStopTheRest() {
        Action damage = new Action.Damage(Target.AROUND, 5, 8);

        actions.run(
                ANA,
                List.of(
                        new Action.AddEnergy("blood", 5),
                        new Action.Sound("nope"),
                        new Action.EnterForm("demo:wolf"),
                        new Action.LeaveForm(),
                        new Action.Signal("fed", 2),
                        new Action.Xp(40),
                        new Action.Unlock("demo:mage"),
                        damage));

        assertThat(calls)
                .containsExactly(
                        "add [blood, 5.0]",
                        "enter [demo:wolf]",
                        "leave []",
                        "signal [fed, 2]",
                        "addXp [40]",
                        "unlock [demo:mage]",
                        "world " + damage);
        assertThat(problems).containsExactly("no such sound");
    }

    @Test
    void aReactionRunsWhenItsSignalFiresAndInstanceActionsReachTheWorld() {
        actions.on("demo:go", List.of(new Action.EnterInstance("demo:realm"), new Action.LeaveInstance()));

        actions.onSignal(ANA, "demo:other");
        assertThat(calls).isEmpty();
        actions.onSignal(ANA, "demo:go");

        assertThat(calls)
                .containsExactly(
                        "world " + new Action.EnterInstance("demo:realm"), "world " + new Action.LeaveInstance());
    }

    @Test
    void aRepeatRunsAtOnceAndThenOnItsBeat() {
        List<Duration> delays = new ArrayList<>();
        List<Runnable> waiting = new ArrayList<>();
        actions.later((delay, work) -> {
            delays.add(delay);
            waiting.add(work);
        });
        Action xp = new Action.Xp(5);

        actions.run(ANA, List.of(new Action.Repeat(3, Duration.ofSeconds(2), List.of(xp))));

        assertThat(calls).containsExactly("addXp [5]");
        assertThat(delays).containsExactly(Duration.ofSeconds(2), Duration.ofSeconds(4));
        waiting.forEach(Runnable::run);
        assertThat(calls).containsExactly("addXp [5]", "addXp [5]", "addXp [5]");
    }

    @Test
    void aFlagGoesToWhoKeepsFlagsAndNotToTheWorld() {
        List<String> set = new ArrayList<>();
        actions.onFlag((player, flag) -> set.add(player.equals(ANA) + " " + flag.name() + " " + flag.on()));

        actions.run(ANA, List.of(new Action.Flag("demo:oath", true), new Action.Flag("demo:oath", false)));

        assertThat(set).containsExactly("true demo:oath true", "true demo:oath false");
        assertThat(calls).isEmpty();
    }

    @Test
    void healBurstAndEffectReachTheWorldAsWritten() {
        Action heal = new Action.Heal(Target.SELF, 0, 4);
        Action burst = new Action.Burst(Target.AROUND, 5, "demo:ember", 2, 1);
        Action effect = new Action.Effect(Target.AROUND, 4, "Lucky", Duration.ofSeconds(5));

        actions.run(ANA, List.of(heal, burst, effect));

        assertThat(calls).containsExactly("world " + heal, "world " + burst, "world " + effect);
    }

    @Test
    void aStrongerCastHealsAndBurstsForMoreAndLeavesEffectsAlone() {
        List<Action> done = new ArrayList<>();
        PowersApi twice = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {PowersApi.class},
                (proxy, method, args) -> args[1].equals(ActionService.POWER + "fire") ? 1.0 : 0.0);
        ActionService strong = new ActionService(
                (player, action) -> done.add(action),
                twice,
                recorder(EnergiesApi.class),
                recorder(FormsApi.class),
                recorder(ProgressApi.class),
                recorder(LevelsApi.class),
                recorder(ChoicesApi.class),
                recorder(net.ofatech.helixcore.api.SummonsApi.class),
                (message, error) -> problems.add(error.getMessage()),
                java.time.Clock.systemUTC());
        Action effect = new Action.Effect(Target.SELF, 0, "Lucky", Duration.ofSeconds(5));

        strong.cast(
                ANA,
                "Fire",
                Duration.ZERO,
                List.of(
                        new Action.Heal(Target.SELF, 0, 4),
                        new Action.Burst(Target.AROUND, 5, "demo:ember", 2, 1),
                        effect));

        assertThat(done)
                .containsExactly(
                        new Action.Heal(Target.SELF, 0, 8),
                        new Action.Burst(Target.AROUND, 5, "demo:ember", 4, 2),
                        effect);
    }

    @Test
    void aTimedBonusIsGivenAndTakenAwayWhenItsTimeIsUp() {
        actions.run(ANA, List.of(new Action.Bonus("demo:speed", 1.5, Duration.ofSeconds(4))));
        assertThat(calls).containsExactly("set [bonus:demo:speed, [" + new TraitBonus("demo:speed", 1.5) + "]]");

        now = now.plusSeconds(3);
        actions.tick();
        assertThat(calls).hasSize(1);

        now = now.plusSeconds(1);
        actions.tick();
        actions.tick();
        assertThat(calls).hasSize(2).last().isEqualTo("set [bonus:demo:speed, []]");
    }

    @Test
    void summonsLeaveTheCallingThreadInOrder() {
        List<Runnable> elsewhere = new ArrayList<>();
        actions.summoning(elsewhere::add);

        actions.run(ANA, List.of(new Action.Summon("wolf"), new Action.Dismiss()));
        actions.run(ANA, List.of(new Action.Capture()));
        assertThat(calls).isEmpty();

        // One at a time: the next is handed over when the one before is done.
        assertThat(elsewhere).hasSize(1);
        elsewhere.remove(0).run();
        assertThat(calls).containsExactly("call [wolf]");
        elsewhere.remove(0).run();
        elsewhere.remove(0).run();
        assertThat(calls).containsExactly("call [wolf]", "dismiss []", "captureRecent []");
        assertThat(elsewhere).isEmpty();
    }

    @Test
    void aSummonOfAPlayerWhoLeftIsNotCalledAndTheNextStillIs() {
        List<Runnable> elsewhere = new ArrayList<>();
        actions.summoning(elsewhere::add);
        boolean[] here = {true};
        actions.present(holder -> here[0]);

        actions.run(ANA, List.of(new Action.Summon("wolf")));
        here[0] = false;
        elsewhere.remove(0).run();
        assertThat(calls).isEmpty();

        here[0] = true;
        actions.run(ANA, List.of(new Action.Summon("bear")));
        elsewhere.remove(0).run();
        assertThat(calls).containsExactly("call [bear]");
    }

    private final List<String> told = new ArrayList<>();
    private boolean anyOut;
    private final List<java.util.function.Consumer<Boolean>> started = new ArrayList<>();

    private ActionService paying(net.ofatech.controlcore.domain.result.Result<?> answer, RuntimeException fails) {
        var summons = (net.ofatech.helixcore.api.SummonsApi) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.api.SummonsApi.class},
                (proxy, method, args) -> {
                    if (fails != null) {
                        throw fails;
                    }
                    return "call".equals(method.getName()) && "good".equals(args[1])
                            ? net.ofatech.controlcore.domain.result.Result.success(null)
                            : answer;
                });
        ActionService service = new ActionService(
                new net.ofatech.helixcore.domain.ports.ActionWorld() {
                    @Override
                    public void run(net.ofatech.controlcore.domain.model.PlayerId player, Action action) {
                        calls.add("world " + action);
                    }

                    @Override
                    public void instance(
                            net.ofatech.controlcore.domain.model.PlayerId player,
                            Action action,
                            java.util.function.Consumer<Boolean> done) {
                        started.add(done);
                    }

                    @Override
                    public boolean holds(net.ofatech.controlcore.domain.model.PlayerId player) {
                        return held;
                    }
                },
                (PowersApi) Proxy.newProxyInstance(
                        getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> 0.0),
                recorder(EnergiesApi.class),
                recorder(FormsApi.class),
                recorder(ProgressApi.class),
                recorder(LevelsApi.class),
                recorder(ChoicesApi.class),
                summons,
                (message, error) -> problems.add(message),
                Clock.systemUTC());
        service.purchases(
                (player, why, givenBack) ->
                        told.add((why == null ? "-" : why.code()) + (givenBack ? " given back" : " kept")),
                player -> anyOut);
        return service;
    }

    private static final net.ofatech.controlcore.domain.result.Result<?> NO =
            net.ofatech.controlcore.domain.result.Result.failure(
                    net.ofatech.controlcore.domain.result.Error.conflict("Summon.Busy", "Busy."));

    private int bought(ActionService service, Action... list) {
        int[] given = {0};
        net.ofatech.helixcore.application.Purchase.during(
                () -> given[0]++, () -> {}, () -> service.run(ANA, List.of(list)));
        return given[0];
    }

    @Test
    void aPaidSummonThatIsRefusedIsGivenBackOnceAndThePlayerToldWhy() {
        ActionService service = paying(NO, null);

        assertThat(bought(service, new Action.Summon("wolf"), new Action.Capture()))
                .isEqualTo(1);
        assertThat(told).containsExactly("Summon.Busy given back");
        service.run(ANA, List.of(new Action.Summon("wolf")));
        assertThat(told).as("an unpaid one is nobody's refund").hasSize(1);
    }

    @Test
    void thePriceStaysWhenSomethingElseWasGivenToo() {
        ActionService service = paying(NO, null);

        assertThat(bought(service, new Action.Summon("wolf"), new Action.Xp(5))).isZero();
        assertThat(bought(service, new Action.Summon("wolf"), new Action.Summon("good")))
                .isZero();
        assertThat(told).containsExactly("Summon.Busy kept", "Summon.Busy kept");
    }

    @Test
    void aSummonThatHappenedOrMayHaveIsNotGivenBack() {
        assertThat(bought(paying(NO, null), new Action.Summon("good"))).isZero();
        assertThat(bought(paying(NO, new IllegalStateException("late")), new Action.Summon("wolf")))
                .isZero();
        assertThat(told).isEmpty();
        assertThat(problems).anyMatch(line -> line.contains("stays paid"));
    }

    @Test
    void aDismissalWithNothingOutIsGivenBack() {
        ActionService service = paying(NO, null);

        assertThat(bought(service, new Action.Dismiss())).isEqualTo(1);
        anyOut = true;
        assertThat(bought(service, new Action.Dismiss())).isZero();
    }

    @Test
    void aPlayerWhoLeftBeforeTheSummonGetsThePriceBack() {
        ActionService service = paying(NO, null);
        boolean[] here = {true};
        service.present(player -> here[0]);
        List<Runnable> elsewhere = new ArrayList<>();
        service.summoning(elsewhere::add);
        int[] given = {0};
        net.ofatech.helixcore.application.Purchase.during(
                () -> given[0]++, () -> {}, () -> service.run(ANA, List.of(new Action.Summon("good"))));

        here[0] = false;
        elsewhere.forEach(Runnable::run);

        assertThat(given[0]).isEqualTo(1);
        assertThat(bought(service, new Action.Summon("good"))).isEqualTo(1);
    }

    @Test
    void aCastThatEndsLaterKeepsWhatWasPaid() {
        ActionService service = paying(NO, null);
        List<Runnable> waiting = new ArrayList<>();
        service.later((delay, work) -> waiting.add(work));
        int[] given = {0};
        net.ofatech.helixcore.application.Purchase.during(
                () -> given[0]++,
                () -> {},
                () -> service.cast(ANA, "demo", Duration.ofSeconds(1), List.of(new Action.Summon("wolf"))));

        waiting.forEach(Runnable::run);

        assertThat(given[0]).isEqualTo(1);
    }

    private void answer(boolean opened) {
        started.forEach(done -> done.accept(opened));
        started.clear();
    }

    @Test
    void anInstanceThatDoesNotStartCostsNothing() {
        ActionService service = paying(NO, null);
        for (Action action : List.of(new Action.EnterInstance("demo:realm"), new Action.LeaveInstance())) {
            int before = told.size();
            int[] given = {0};
            int[] stood = {0};
            net.ofatech.helixcore.application.Purchase.during(
                    () -> given[0]++, () -> stood[0]++, () -> service.run(ANA, List.of(action)));
            assertThat(stood[0]).as("waits for the game").isZero();
            answer(false);
            assertThat(given[0]).as(action.toString()).isEqualTo(1);
            assertThat(stood[0]).isZero();
            assertThat(told.subList(before, told.size())).containsExactly("Instance.NotStarted given back");
        }
    }

    private boolean held;

    @Test
    void aHeldPlayersPriceComesBackWithoutSayingThatThePlaceDidNotOpen() {
        held = true;
        ActionService service = paying(NO, null);

        bought(service, new Action.EnterInstance("demo:realm"));
        answer(false);

        assertThat(told).containsExactly("- given back");
    }

    @Test
    void anInstanceThatStartsOrComesWithSomethingElseIsPaidFor() {
        ActionService service = paying(NO, null);
        assertThat(bought(service, new Action.EnterInstance("demo:realm"))).isZero();
        answer(true);
        assertThat(told).isEmpty();
        int[] given = {0};
        net.ofatech.helixcore.application.Purchase.during(
                () -> given[0]++,
                () -> {},
                () -> service.run(ANA, List.of(new Action.EnterInstance("demo:realm"), new Action.Xp(5))));
        answer(false);
        assertThat(given[0]).isZero();
        assertThat(told).containsExactly("Instance.NotStarted kept");
        service.run(ANA, List.of(new Action.EnterInstance("demo:realm")));
        answer(false);
        assertThat(told).as("an unpaid one is nobody's refund").hasSize(1);
    }

    @Test
    void aCastThatEndsInAnInstanceThatDoesNotStartGivesThePriceBack() {
        ActionService service = paying(NO, null);
        List<Runnable> waiting = new ArrayList<>();
        service.later((delay, work) -> waiting.add(work));
        int[] given = {0};
        net.ofatech.helixcore.application.Purchase.during(
                () -> given[0]++,
                () -> {},
                () -> service.cast(
                        ANA, "demo", Duration.ofSeconds(1), List.of(new Action.EnterInstance("demo:realm"))));
        waiting.forEach(Runnable::run);
        answer(false);
        assertThat(given[0]).isEqualTo(1);
    }

    @Test
    void aPurchaseIsCountedOnlyOnceItsPriceStands() {
        ActionService service = paying(NO, null);
        List<Runnable> elsewhere = new ArrayList<>();
        service.summoning(elsewhere::add);
        List<String> counted = new ArrayList<>();
        var shop = new net.ofatech.helixcore.application.progress.ShopService(
                net.ofatech.helixcore.application.TestTables.fresh(),
                new net.ofatech.helixcore.domain.ports.Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 100;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return true;
                    }
                },
                service::run,
                (player, signal) -> counted.add(signal));
        offer(shop, "demo:away", new Action.Dismiss());
        offer(shop, "demo:wolf", new Action.Summon("good"));
        offer(shop, "demo:xp", new Action.Xp(5));

        shop.buy(ANA, "demo:xp");
        assertThat(counted).as("nothing to wait for").containsExactly("buy:demo:xp");
        counted.clear();
        shop.buy(ANA, "demo:away");
        shop.buy(ANA, "demo:wolf");
        assertThat(counted).as("not settled yet").isEmpty();
        while (!elsewhere.isEmpty()) {
            elsewhere.removeFirst().run();
        }

        assertThat(counted).as("the refunded one never counts").containsExactly("buy:demo:wolf");
    }

    private static void offer(net.ofatech.helixcore.application.progress.ShopService shop, String id, Action gives) {
        shop.register(new net.ofatech.helixcore.domain.model.progress.Offer(
                id, id, new net.ofatech.helixcore.domain.model.ability.Cost("gold", 1), List.of(gives)));
    }

    @Test
    void aWoundUpCastIsCountedWhenItsSummonIsSettled() {
        ActionService service = paying(NO, null);
        List<Runnable> waiting = new ArrayList<>();
        service.later((delay, work) -> waiting.add(work));
        int[] counted = {0};
        net.ofatech.helixcore.application.Purchase.during(
                () -> {},
                () -> counted[0]++,
                () -> service.cast(ANA, "demo", Duration.ofSeconds(1), List.of(new Action.Summon("good"))));
        assertThat(counted[0]).isZero();

        waiting.forEach(Runnable::run);

        assertThat(counted[0]).isEqualTo(1);
    }

    @Test
    void grabAndHurlGoToWhoeverDoesTheWorld() {
        List<Action> done = new java.util.ArrayList<>();
        actions.onConstruct((player, action) -> done.add(action));

        actions.run(ANA, List.of(new Action.Grab(20, 4), new Action.Hurl(25)));

        assertThat(done).containsExactly(new Action.Grab(20, 4), new Action.Hurl(25));
    }

    @Test
    void takingItemsAndAgingAndRerollingReachWhoDoesThem() {
        actions.onTakeItem((player, take) -> calls.add("take " + take.itemId() + " " + take.quantity()));
        actions.onAge((player, age) -> calls.add("age " + age.agingId() + " " + age.days()));
        actions.onReroll((player, gene) -> calls.add("reroll " + gene));

        actions.run(
                ANA,
                List.of(
                        new Action.TakeItem("Coin", 3),
                        new Action.Age("demo:age", -5),
                        new Action.Reroll("demo:gene")));

        assertThat(calls).containsExactly("take Coin 3", "age demo:age -5", "reroll demo:gene");
    }

    @Test
    void aCopyGivesTheOthersLastAbilityUntilItsTimeIsUp() {
        PlayerId bo = PlayerId.of(UUID.randomUUID());
        assertThat(actions.copy(ANA, bo, Duration.ofSeconds(10))).isEmpty();
        actions.onSignal(bo, "ability:demo:bite");
        actions.onSignal(bo, "ability:demo:howl");
        calls.clear();

        assertThat(actions.copy(ANA, bo, Duration.ofSeconds(10))).contains("demo:howl");
        assertThat(calls).singleElement().asString().startsWith("set ").contains("demo:howl");

        calls.clear();
        now = now.plusSeconds(9);
        actions.tick();
        assertThat(calls).isEmpty();
        now = now.plusSeconds(1);
        actions.tick();
        assertThat(calls).singleElement().asString().startsWith("set ").doesNotContain("demo:howl");
    }

    @org.junit.jupiter.api.Test
    void aBurstAddsItsShareForEachStack() {
        org.assertj.core.api.Assertions.assertThat(ActionService.burst(2, 3, 0)).isEqualTo(2);
        org.assertj.core.api.Assertions.assertThat(ActionService.burst(2, 3, 4)).isEqualTo(14);
    }

    @org.junit.jupiter.api.Test
    void anActionReachesLivingThingsAndTheActorOnlyWhenAimedAtThem() {
        var self = net.ofatech.helixcore.domain.model.action.Action.Target.SELF;
        var around = net.ofatech.helixcore.domain.model.action.Action.Target.AROUND;
        org.assertj.core.api.Assertions.assertThat(ActionService.reaches(self, true, true, false))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(ActionService.reaches(around, false, true, false))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(ActionService.reaches(around, true, true, false))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(ActionService.reaches(around, false, false, false))
                .isFalse();
    }

    @Test
    void creaturesAroundReachesCreaturesAndNeverAPlayerOrTheUser() {
        var creatures = net.ofatech.helixcore.domain.model.action.Action.Target.CREATURES_AROUND;
        org.assertj.core.api.Assertions.assertThat(ActionService.reaches(creatures, false, true, false))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(ActionService.reaches(creatures, false, true, true))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(ActionService.reaches(creatures, true, true, true))
                .isFalse();
    }

    @Test
    void theTrainActionOpensItsDrill() {
        actions.onTraining((player, drill) -> calls.add("train " + drill));

        actions.run(ANA, List.of(new Action.Train("demo:run")));

        assertThat(calls).containsExactly("train demo:run");
    }

    @org.junit.jupiter.api.Test
    void theCameraShotsKeepTheirPlacesAndTimes() {
        var orbit = ActionService.shot("orbit", 10, 20, 30, 5, 4000);
        org.assertj.core.api.Assertions.assertThat(orbit).hasSize(5);
        org.assertj.core.api.Assertions.assertThat(orbit.get(0)).isEqualTo(new ActionService.Frame(15, 22, 30, 1));
        org.assertj.core.api.Assertions.assertThat(orbit.get(1).z())
                .isCloseTo(35, org.assertj.core.data.Offset.offset(1e-9));
        org.assertj.core.api.Assertions.assertThat(ActionService.shot("front", 10, 20, 30, 4, 2000))
                .containsExactly(new ActionService.Frame(14, 21.8, 30, 1), new ActionService.Frame(12, 21.7, 30, 1));
        // A distance under 1 and a time under 0.2 s are raised to those.
        org.assertj.core.api.Assertions.assertThat(ActionService.shot("above", 10, 20, 30, 0, 0))
                .containsExactly(new ActionService.Frame(11, 22, 30, 0.1f), new ActionService.Frame(11, 23, 30, 0.1f));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ActionService.shot("x", 0, 0, 0, 1, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @org.junit.jupiter.api.Test
    void launchPushGroupBurstAndGiftKeepTheirNumbers() {
        org.assertj.core.api.Assertions.assertThat(ActionService.launch(1, 0.5, 0, 4, 3))
                .containsExactly(4, 5, 0);
        org.assertj.core.api.Assertions.assertThat(ActionService.pushes(0.01)).isFalse();
        org.assertj.core.api.Assertions.assertThat(ActionService.pushes(0.02)).isTrue();
        org.assertj.core.api.Assertions.assertThat(ActionService.inRange(5, 5)).isTrue();
        org.assertj.core.api.Assertions.assertThat(ActionService.inRange(5.1, 5))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(ActionService.hurts(0)).isFalse();
        org.assertj.core.api.Assertions.assertThat(ActionService.hurts(0.5)).isTrue();
        org.assertj.core.api.Assertions.assertThat(ActionService.given(0)).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(ActionService.given(3)).isEqualTo(3);
        org.assertj.core.api.Assertions.assertThat(ActionService.inOrder(java.util.Map.of("b", 2, "a", 1, "c", 3)))
                .containsExactly(1, 2, 3);
    }

    @Test
    void anOfferActionGivesTheOfferAndARefusedPaidOneIsGivenBack() {
        ActionService service = paying(NO, null);
        List<String> given = new ArrayList<>();
        service.offers((player, offer) -> {
            given.add(offer);
            return offer.equals("demo:busy")
                    ? net.ofatech.controlcore.domain.result.Result.failure(
                            net.ofatech.controlcore.domain.result.Error.conflict("Offer.Busy", "Busy."))
                    : net.ofatech.controlcore.domain.result.Result.success("ok");
        });

        service.run(ANA, List.of(new Action.Offer("demo:busy")));
        assertThat(told).as("nothing was paid").isEmpty();
        assertThat(bought(service, new Action.Offer("demo:gift"))).isZero();
        assertThat(bought(service, new Action.Offer("demo:busy"))).isEqualTo(1);

        assertThat(given).containsExactly("demo:busy", "demo:gift", "demo:busy");
        assertThat(told).containsExactly("Offer.Busy given back");
    }

    @Test
    void aRegisteredReactionReachesTheMarks() {
        List<net.ofatech.helixcore.domain.model.action.Reaction> taken = new java.util.ArrayList<>();
        actions.onReaction(taken::add);
        var steam = new net.ofatech.helixcore.domain.model.action.Reaction(
                "demo:steam",
                List.of("wet", "burning"),
                0,
                java.util.Optional.empty(),
                List.of(new Action.Sound("hiss")));

        actions.react(steam);

        assertThat(taken).containsExactly(steam);
    }
}
