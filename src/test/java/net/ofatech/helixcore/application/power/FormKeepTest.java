package net.ofatech.helixcore.application.power;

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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition;
import net.ofatech.helixcore.domain.model.kind.Values;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.model.power.FormSave;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.infrastructure.persistence.JsonStateStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Forms that are still there when a player is back. */
class FormKeepTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final TestSaves saves = new TestSaves();
    private final Map<String, List<Contribution>> sources = new HashMap<>();
    private final List<String> signals = new ArrayList<>();
    private final List<String> switches = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final List<String> logged = new ArrayList<>();
    private Instant now = Instant.parse("2026-11-29T12:00:00Z");
    private boolean night = true;
    private boolean unread;
    private FormService forms;

    private final PlayerFacts facts = new PlayerFacts() {
        @Override
        public boolean inSunlight(PlayerId player) {
            return !night;
        }

        @Override
        public double healthFraction(PlayerId player) {
            return 1;
        }

        @Override
        public boolean night(PlayerId player) {
            return !unread && night;
        }

        @Override
        public java.util.Optional<Boolean> knownNight(PlayerId player) {
            return unread ? java.util.Optional.empty() : java.util.Optional.of(night);
        }
    };

    private final Form wolf = Form.of("demo:wolf", "Wolf", List.of(new TraitBonus("demo:speed", 1.5)))
            .lasting(Duration.ofSeconds(300))
            .withCooldown(Duration.ofSeconds(60));
    private final Form bat = Form.of("demo:bat", "Bat", List.of(new TraitBonus("demo:flight", 1)));

    @BeforeEach
    void start() {
        forms = server();
    }

    // A new server over the same saves, with no form registered.
    private FormService server() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("set")) {
                        @SuppressWarnings("unchecked")
                        List<Contribution> gives = (List<Contribution>) args[2];
                        sources.put((String) args[1], gives);
                    }
                    return null;
                });
        FormService service =
                new FormService(TestTables.fresh(), powers, (player, signal) -> signals.add(signal), new Clock() {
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
        service.keeping(store(), facts, (message, error) -> {
            net.ofatech.helixcore.application.Locks.note(logged, message);
            errors.add(message);
        });
        service.onSwitch((player, from, to) -> switches.add(from + ">" + to));
        service.joined(ANA);
        return service;
    }

    private JsonStateStore<FormSave> store() {
        return new JsonStateStore<>(saves.players(), "form", FormSave.class, FormSave.NONE);
    }

    private void logOut() {
        forms.suspend(ANA);
        forms.forget(ANA);
        forms.joined(ANA);
        signals.clear();
        switches.clear();
    }

    private void restart(Form... registered) {
        forms = server();
        for (Form form : registered) {
            forms.register(form);
        }
    }

    @Test
    void aKeptFormIsGivenAgainOnceWithTheTimeThatWasLeftAndNoSignal() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        now = now.plusSeconds(100);
        logOut();
        assertThat(sources.get("form")).isEmpty();

        now = now.plusSeconds(10_000);
        forms.entered(ANA);
        forms.entered(ANA);

        assertThat(forms.current(ANA)).isPresent();
        assertThat(forms.remaining(ANA)).contains(Duration.ofSeconds(200));
        assertThat(sources.get("form")).containsExactly(new TraitBonus("demo:speed", 1.5));
        assertThat(switches).containsExactly(">demo:wolf");
        assertThat(signals).isEmpty();
    }

    @Test
    void aLeaveToldTwiceKeepsTheFormOnce() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        forms.suspend(ANA);
        forms.forget(ANA);
        now = now.plusSeconds(100);
        forms.suspend(ANA);
        forms.forget(ANA);
        forms.joined(ANA);
        forms.entered(ANA);

        assertThat(forms.remaining(ANA)).contains(Duration.ofSeconds(300));
    }

    @Test
    void theNextJoinGivesItAgainButChangingWorldsNeverDoes() {
        boolean[] broken = {true};
        forms.register(wolf.keptOnLogout((player, asked) -> {
            if (broken[0]) {
                throw new IllegalStateException("not now");
            }
            return true;
        }));
        forms.enter(ANA, "demo:wolf");
        logOut();
        forms.entered(ANA);
        broken[0] = false;
        forms.entered(ANA);
        assertThat(forms.current(ANA)).as("another world, same visit").isEmpty();

        logOut();
        forms.entered(ANA);
        assertThat(forms.current(ANA)).isPresent();
        logOut();
        forms.entered(ANA);
        assertThat(forms.current(ANA)).isPresent();
    }

    @Test
    void aKeptFormIsGivenBackWithNoLockHeld() {
        List<String> held = new ArrayList<>();
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        logOut();
        forms.onSwitch((player, from, to) -> net.ofatech.helixcore.application.Locks.note(held, "switch"));

        forms.entered(ANA);

        net.ofatech.helixcore.application.Locks.assertNone(held);
        assertThat(sources.get("form")).isNotEmpty();
    }

    @Test
    void aSavedFormThatNoModHasIsLoggedWithNoLockHeld() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        logOut();
        restart();

        forms.entered(ANA);

        assertThat(errors).singleElement().asString().contains("demo:wolf");
        net.ofatech.helixcore.application.Locks.assertNone(logged);
    }

    @Test
    void aFormEnteredBeforeArrivingIsNotGivenTwice() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        forms.entered(ANA);
        assertThat(switches).containsExactly(">demo:wolf");
    }

    @Test
    void whatHappensWhileTheConditionIsAskedWins() {
        Runnable[] meanwhile = {() -> {}};
        forms.register(wolf.keptOnLogout((player, asked) -> {
            meanwhile[0].run();
            return true;
        }));
        forms.register(bat);
        forms.enter(ANA, "demo:wolf");
        logOut();
        meanwhile[0] = () -> elsewhere(() -> forms.forget(ANA));
        forms.entered(ANA);
        assertThat(forms.current(ANA)).as("the player left").isEmpty();

        meanwhile[0] = () -> elsewhere(() -> {
            forms.enter(ANA, "demo:bat");
            forms.leave(ANA);
        });
        forms.entered(ANA);
        assertThat(forms.current(ANA)).as("the save was replaced").isEmpty();
        assertThat(errors).as("nothing waited for our lock").isEmpty();
    }

    // Fails instead of hanging when the caller holds the lock the work needs.
    private static void elsewhere(Runnable work) {
        CompletableFuture.runAsync(work).orTimeout(2, TimeUnit.SECONDS).join();
    }

    @Test
    void aLateArrivalAfterThePlayerStartedLeavingGivesNothing() {
        Runnable[] meanwhile = {() -> {}};
        forms.register(wolf.keptOnLogout((player, asked) -> {
            meanwhile[0].run();
            return true;
        }));
        forms.enter(ANA, "demo:wolf");
        logOut();
        meanwhile[0] = () -> forms.suspend(ANA);
        forms.entered(ANA);
        assertThat(forms.current(ANA))
                .as("leaving while the condition is asked")
                .isEmpty();

        forms.forget(ANA);
        forms.joined(ANA);
        meanwhile[0] = () -> {};
        forms.entered(ANA);
        forms.suspend(ANA);
        forms.entered(ANA);
        assertThat(forms.current(ANA)).as("arriving after leaving").isEmpty();

        forms.forget(ANA);
        forms.joined(ANA);
        forms.suspend(ANA);
        forms.entered(ANA);
        assertThat(forms.current(ANA)).as("first arrival after leaving").isEmpty();
    }

    // The leave handler runs suspend and then forget; the world may run the queued arrival only afterwards.
    @Test
    void anArrivalThatRunsAfterTheLeaveHandlerGivesNothing() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        forms.suspend(ANA);
        forms.forget(ANA);
        switches.clear();

        forms.entered(ANA);

        assertThat(forms.current(ANA)).isEmpty();
        assertThat(switches).isEmpty();
        forms.joined(ANA);
        forms.entered(ANA);
        assertThat(forms.current(ANA)).as("the next visit").isPresent();
    }

    @Test
    void anAnswerNotKnownIsAskedAgainInTheSameVisit() {
        forms.register(wolf.keptOnLogout(GeneTrigger.Condition.knownNight()));
        forms.enter(ANA, "demo:wolf");
        logOut();
        unread = true;
        forms.entered(ANA);
        List<PlayerId> asked = new ArrayList<>();
        BiConsumer<PlayerId, Runnable> onWorld = (player, work) -> {
            asked.add(player);
            work.run();
        };
        forms.askAgain(onWorld);
        assertThat(asked).as("not at once").isEmpty();

        now = now.plusSeconds(5);
        forms.askAgain(onWorld);
        assertThat(forms.current(ANA)).as("still not known").isEmpty();
        unread = false;
        now = now.plusSeconds(5);
        forms.askAgain(onWorld);
        assertThat(forms.current(ANA)).isPresent();

        now = now.plusSeconds(5);
        forms.askAgain(onWorld);
        assertThat(asked).as("answered").hasSize(2);
    }

    @Test
    void nothingIsAskedAgainAfterThePlayerLeft() {
        forms.register(wolf.keptOnLogout(GeneTrigger.Condition.knownNight()));
        forms.enter(ANA, "demo:wolf");
        logOut();
        unread = true;
        forms.entered(ANA);
        forms.suspend(ANA);
        forms.forget(ANA);

        now = now.plusSeconds(5);
        List<PlayerId> asked = new ArrayList<>();
        forms.askAgain((player, work) -> asked.add(player));

        assertThat(asked).isEmpty();
    }

    @Test
    void aFormWhoseTimeIsUpEndsAtLogoutInsteadOfBeingSaved() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        now = now.plusSeconds(301);
        logOut();
        forms.entered(ANA);

        assertThat(forms.current(ANA)).isEmpty();
        assertThat(switches).isEmpty();
        assertThat(forms.enter(ANA, "demo:wolf").error().code()).isEqualTo("Form.OnCooldown");
    }

    @Test
    void aFormThatIsNotKeptEndsAtLogout() {
        forms.register(wolf);
        forms.enter(ANA, "demo:wolf");
        logOut();
        forms.entered(ANA);
        assertThat(forms.current(ANA)).isEmpty();
    }

    @Test
    void aWerewolfWhoLeavesAtNightAndJoinsByDayIsHimselfAndHisCooldownCountsFromWhenHeLeft() {
        Form werewolf = wolf.keptOnLogout((player, asked) -> asked.night(player));
        forms.register(werewolf);
        forms.enter(ANA, "demo:wolf");
        logOut();

        night = false;
        now = now.plusSeconds(20);
        forms.entered(ANA);

        assertThat(forms.current(ANA)).isEmpty();
        assertThat(switches).isEmpty();
        assertThat(forms.enter(ANA, "demo:wolf").error().toString()).contains("seconds=40");
        night = true;
        logOut();
        forms.entered(ANA);
        assertThat(forms.current(ANA)).as("the save was dropped").isEmpty();
        now = now.plusSeconds(40);
        assertThat(forms.enter(ANA, "demo:wolf").isSuccess()).isTrue();
    }

    @Test
    void loggingOutAndInDoesNotSkipTheCooldownOfAKeptForm() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        forms.leave(ANA);
        logOut();
        restart(wolf.keptOnLogout());

        now = now.plusSeconds(10);
        assertThat(forms.enter(ANA, "demo:wolf").error().toString()).contains("seconds=50");
        forms.entered(ANA);
        assertThat(forms.current(ANA)).isEmpty();
    }

    @Test
    void aConditionNobodyCanAnswerLeavesTheSaveUntouched() {
        forms.register(wolf.keptOnLogout(Condition.is("gone:moon", Values.NONE)));
        forms.enter(ANA, "demo:wolf");
        logOut();
        FormSave saved = store().load(ANA);

        now = now.plusSeconds(10);
        forms.entered(ANA);
        assertThat(forms.current(ANA)).isEmpty();
        now = now.plusSeconds(120);
        forms.tick();
        logOut();

        assertThat(store().load(ANA)).isEqualTo(saved);
        restart(wolf.keptOnLogout());
        forms.entered(ANA);
        assertThat(forms.current(ANA)).isPresent();
    }

    @Test
    void theSaveOfAFormThatIsNotRegisteredWaitsForItsMod() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        logOut();
        FormSave saved = store().load(ANA);

        restart();
        forms.entered(ANA);
        logOut();
        forms.entered(ANA);
        assertThat(store().load(ANA)).isEqualTo(saved);
        assertThat(errors).singleElement().asString().contains("demo:wolf");

        restart(wolf.keptOnLogout());
        forms.entered(ANA);
        assertThat(forms.current(ANA)).isPresent();
    }

    @Test
    void theSaveOfAFormThatIsNoLongerKeptIsDropped() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        logOut();
        restart(wolf);
        forms.entered(ANA);
        assertThat(forms.current(ANA)).isEmpty();
        assertThat(store().load(ANA).form()).isNull();
    }

    @Test
    void enteringAnotherFormReplacesTheSavedOne() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        logOut();
        restart(bat);
        forms.enter(ANA, "demo:bat");
        assertThat(store().load(ANA).form()).isNull();
    }

    @Test
    void afterACrashTheFormIsThereWithTheTimeOfTheLastMinute() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        for (int second = 0; second < 90; second++) {
            now = now.plusSeconds(1);
            forms.tick();
        }
        restart(wolf.keptOnLogout());
        forms.entered(ANA);

        assertThat(forms.remaining(ANA).orElseThrow()).isBetween(Duration.ofSeconds(210), Duration.ofSeconds(270));
    }

    @Test
    void aKeptFormThatRunsOutIsNotGivenAgain() {
        forms.register(wolf.keptOnLogout());
        forms.enter(ANA, "demo:wolf");
        now = now.plusSeconds(300);
        forms.tick();
        assertThat(store().load(ANA).form()).isNull();
    }
}
