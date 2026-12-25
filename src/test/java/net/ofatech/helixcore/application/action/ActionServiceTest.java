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
}
