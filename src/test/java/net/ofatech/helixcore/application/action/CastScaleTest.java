package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.api.ChoicesApi;
import net.ofatech.helixcore.api.EnergiesApi;
import net.ofatech.helixcore.api.FormsApi;
import net.ofatech.helixcore.api.LevelsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.api.SummonsApi;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Action.Target;
import org.junit.jupiter.api.Test;

/** A cast: a wind-up a hit can break, and the caster's power in its school. */
class CastScaleTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private Instant now = Instant.parse("2026-12-01T12:00:00Z");
    private final Map<String, Double> traits = new HashMap<>();
    private final List<Action> done = new ArrayList<>();
    private final List<Duration> waits = new ArrayList<>();
    private final List<Runnable> waiting = new ArrayList<>();
    private final List<PlayerId> broken = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private <T> T quiet(Class<T> type) {
        return (T) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {type},
                (proxy, method, args) -> method.getName().equals("trait") ? traits.getOrDefault(args[1], 0.0) : null);
    }

    private ActionService service() {
        ActionService actions = new ActionService(
                (player, action) -> done.add(action),
                quiet(PowersApi.class),
                quiet(EnergiesApi.class),
                quiet(FormsApi.class),
                quiet(ProgressApi.class),
                quiet(LevelsApi.class),
                quiet(ChoicesApi.class),
                quiet(SummonsApi.class),
                (message, error) -> {},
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
        actions.later((delay, work) -> {
            waits.add(delay);
            waiting.add(work);
        });
        actions.onCastBroken(broken::add);
        return actions;
    }

    @Test
    void aCastWaitsGrowsWithItsSchoolAndBreaksWhenTheCasterIsHurt() {
        ActionService actions = service();
        List<Action> fireball = List.of(new Action.Damage(Target.LOOKED_AT, 10, 20));

        actions.cast(ANA, "Fire", Duration.ZERO, fireball);
        assertThat(done).as("no wind-up, no power").containsExactly(new Action.Damage(Target.LOOKED_AT, 10, 20));

        done.clear();
        traits.put("helixcore:power:fire", 0.5);
        traits.put("helixcore:cast-speed", 0.25);
        actions.cast(ANA, "Fire", Duration.ofSeconds(2), fireball);
        assertThat(done).as("still winding up").isEmpty();
        assertThat(waits).containsExactly(Duration.ofMillis(1500));
        waiting.remove(0).run();
        assertThat(done).containsExactly(new Action.Damage(Target.LOOKED_AT, 10, 30));

        done.clear();
        actions.cast(ANA, "Fire", Duration.ofSeconds(2), fireball);
        now = now.plusSeconds(1);
        actions.hurt(ANA);
        waiting.remove(0).run();
        assertThat(done).as("the hit broke it").isEmpty();
        assertThat(broken).containsExactly(ANA);

        traits.put("helixcore:steady-casting", 1.0);
        actions.cast(ANA, "Fire", Duration.ofSeconds(2), fireball);
        now = now.plusSeconds(1);
        actions.hurt(ANA);
        waiting.remove(0).run();
        assertThat(done).as("a steady caster finishes").hasSize(1);
    }

    @Test
    void anActionsApiThatDoesNotKnowCastingRunsTheActionsAtOnce() {
        List<List<Action>> ran = new ArrayList<>();
        ActionsApi plain = new ActionsApi() {
            @Override
            public void run(PlayerId player, List<Action> actions) {
                ran.add(actions);
            }

            @Override
            public void on(String signal, List<Action> actions) {}
        };
        List<Action> spell = List.of(new Action.Xp(1));
        plain.cast(ANA, "fire", Duration.ofSeconds(2), spell);
        assertThat(ran).containsExactly(spell);
    }

    @Test
    void aStatusFromSomeoneElseIsStillThereWhenThePlayerComesBack() {
        List<String> set = new ArrayList<>();
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("set")) {
                        set.add(args[1] + "=" + ((List<?>) args[2]).size());
                    }
                    return method.getName().equals("trait") ? 0.0 : null;
                });
        ActionService actions = new ActionService(
                (player, action) -> {},
                powers,
                quiet(EnergiesApi.class),
                quiet(FormsApi.class),
                quiet(ProgressApi.class),
                quiet(LevelsApi.class),
                quiet(ChoicesApi.class),
                quiet(SummonsApi.class),
                (message, error) -> {},
                Clock.fixed(now, ZoneOffset.UTC));
        actions.status(ANA, new Action.Bonus("helixcore:silenced", 1, Duration.ofMinutes(5)));
        actions.forget(ANA);
        set.clear();
        actions.restore(ANA);
        assertThat(set).as("leaving cured nothing").containsExactly("status:helixcore:silenced=1");

        set.clear();
        actions.dispel(ANA);
        actions.restore(ANA);
        assertThat(set).as("dispelled for good").containsExactly("status:helixcore:silenced=0");
    }
}
