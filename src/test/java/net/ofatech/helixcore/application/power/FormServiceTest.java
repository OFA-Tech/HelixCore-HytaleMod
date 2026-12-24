package net.ofatech.helixcore.application.power;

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
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Form;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FormServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Map<String, List<Contribution>> sources = new HashMap<>();
    private final List<String> signals = new ArrayList<>();
    private Instant now = Instant.parse("2026-11-29T12:00:00Z");
    private FormService forms;

    @BeforeEach
    void start() {
        // Only set() matters here: the forms give through one source.
        PowersApi powers = (PowersApi) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("set")) {
                        @SuppressWarnings("unchecked")
                        List<Contribution> gives = (List<Contribution>) args[2];
                        sources.put((String) args[1], gives);
                    }
                    return null;
                });
        forms = new FormService(TestTables.fresh(), powers, (player, signal) -> signals.add(signal), new Clock() {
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
        forms.register(Form.of("demo:wolf", "Wolf", List.of(new TraitBonus("demo:speed", 1.5)))
                .lasting(Duration.ofSeconds(30))
                .withCooldown(Duration.ofSeconds(60)));
        forms.register(Form.of("demo:bat", "Bat", List.of(new TraitBonus("demo:flight", 1))));
    }

    @Test
    void aFormGivesWhileHeldAndEndsByItselfWhenItsTimeIsUp() {
        assertThat(forms.enter(ANA, "demo:nope").error().code()).isEqualTo("Form.Unknown");
        assertThat(forms.enter(ANA, "demo:wolf").isSuccess()).isTrue();
        assertThat(sources.get("form")).containsExactly(new TraitBonus("demo:speed", 1.5));
        assertThat(signals).containsExactly("form:demo:wolf");
        assertThat(forms.remaining(ANA)).contains(Duration.ofSeconds(30));

        now = now.plusSeconds(29);
        forms.tick();
        assertThat(forms.current(ANA)).isPresent();

        now = now.plusSeconds(1);
        forms.tick();
        assertThat(forms.current(ANA)).isEmpty();
        assertThat(sources.get("form")).isEmpty();
    }

    @Test
    void aFormCannotBeEnteredAgainUntilItsCooldownIsOver() {
        forms.enter(ANA, "demo:wolf");
        forms.leave(ANA);

        assertThat(forms.enter(ANA, "demo:wolf").error().code()).isEqualTo("Form.OnCooldown");
        now = now.plusSeconds(60);
        assertThat(forms.enter(ANA, "demo:wolf").isSuccess()).isTrue();
    }

    @Test
    void enteringAnotherFormEndsTheFirstAndStartsItsCooldown() {
        forms.enter(ANA, "demo:wolf");
        forms.enter(ANA, "demo:bat");

        assertThat(forms.current(ANA).map(Form::id)).contains("demo:bat");
        assertThat(sources.get("form")).containsExactly(new TraitBonus("demo:flight", 1));
        assertThat(forms.remaining(ANA)).isEmpty();
        assertThat(forms.enter(ANA, "demo:wolf").error().code()).isEqualTo("Form.OnCooldown");
        assertThat(forms.current(ANA).map(Form::id)).contains("demo:bat");
    }
}
