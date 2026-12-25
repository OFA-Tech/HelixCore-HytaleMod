package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.ports.Energy;
import org.junit.jupiter.api.Test;

/** A form that costs something every second it is held. */
class FormUpkeepTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private double ki = 10;
    private final List<String> told = new ArrayList<>();

    private final PowersApi powers = (PowersApi)
            Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (p, m, a) -> null);

    private boolean refuses;

    @Test
    void aFormIsPaidForEverySecondAndEndsWhenItCannotBe() {
        FormService forms = forms();
        forms.enter(ANA, "calm");
        forms.pay();
        assertThat(ki).as("a form with no upkeep costs nothing").isEqualTo(10);

        forms.enter(ANA, "super");
        forms.pay();
        forms.pay();
        assertThat(ki).isEqualTo(2);
        assertThat(forms.current(ANA)).isPresent();

        forms.pay();
        assertThat(forms.current(ANA)).as("it could not be paid").isEmpty();
        assertThat(ki).as("and nothing was taken for the second it ended").isEqualTo(2);
        assertThat(told).containsExactly("Super Form: You cannot hold it any longer.");
    }

    @Test
    void aFormWhoseUpkeepIsRefusedEnds() {
        FormService forms = forms();
        forms.enter(ANA, "super");
        refuses = true;
        forms.pay();

        assertThat(forms.current(ANA)).isEmpty();
    }

    private FormService forms() {
        FormService forms = new FormService(TestTables.fresh(), powers, (player, signal) -> {}, Clock.systemUTC());
        forms.upkeep(
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return ki;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        if (refuses || ki < amount) {
                            return false;
                        }
                        ki -= amount;
                        return true;
                    }
                },
                (player, title, body) -> told.add(title + ": " + body));
        forms.register(Form.of("super", "Super Form", List.of()).costing(new Cost("ki", 4)));
        forms.register(Form.of("calm", "Calm", List.of()));

        return forms;
    }
}
