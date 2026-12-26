package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.progress.Drill;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** What a finished drill pays. */
class TrainingServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private double gain = 1;
    private final List<String> signals = new ArrayList<>();
    private final Map<PlayerId, Resource.State> saved = new HashMap<>();
    private final EnergyService energies = new EnergyService(
            TestTables.fresh(),
            new Energy() {
                @Override
                public double available(PlayerId player, String resource) {
                    return 0;
                }

                @Override
                public boolean spend(PlayerId player, String resource, double amount) {
                    return true;
                }
            },
            new StateStore<>() {
                @Override
                public Resource.State load(PlayerId player) {
                    return saved.getOrDefault(player, Resource.State.EMPTY);
                }

                @Override
                public void save(PlayerId player, Resource.State state) {
                    saved.put(player, state);
                }
            },
            (player, energy) -> true,
            (player, energy) -> false,
            Clock.systemUTC());
    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] {PowersApi.class},
            (proxy, method, args) -> method.getName().equals("trait") ? gain : null);
    private final TrainingService training = new TrainingService(
            TestTables.fresh(), energies, powers, (player, signal, amount) -> signals.add(signal + " " + amount));
    private final Drill drill = new Drill("my:run", "Run", Drill.Kind.TIMING, 3, 9, Duration.ofSeconds(10), "chi", 2);

    TrainingServiceTest() {
        energies.register(new Resource("chi", "Chi", 100, 0, true));
    }

    @Test
    void aFinishedDrillFiresItsSignalsAndPaysByTheGainTrait() {
        gain = 1.5;

        assertThat(training.pay(ANA, drill, 4)).isEqualTo("Earned 12.0.");

        assertThat(signals).containsExactly("training 4", "training:my:run 4");
        assertThat(energies.summary(ANA)).isEqualTo("Chi 12/100");
    }

    @Test
    void aGainOfZeroPaysNothing() {
        gain = 0;

        assertThat(training.pay(ANA, drill, 4)).isEmpty();

        assertThat(energies.summary(ANA)).isEqualTo("Chi 0/100");
    }

    @Test
    void aDrillNobodyRegisteredIsRefused() {
        assertThat(training.open(ANA, "my:none")).isFalse();
    }

    @Test
    void anOpenedDrillReachesThePlayerAndPaysWhenItsPlayEnds() {
        var shown = new ArrayList<net.ofatech.helixcore.application.hud.DrillSession>();
        training.onOpen((player, session) -> shown.add(session));
        training.register(
                "my", 0, new Drill("my:keys", "Keys", Drill.Kind.SEQUENCE, 1, 2, Duration.ofMinutes(1), "chi", 2));

        assertThat(training.open(ANA, "my:keys")).isTrue();
        var session = shown.getFirst();
        while (!session.view().over()) {
            String glyph = session.view().track().stream()
                    .filter(net.ofatech.helixcore.application.hud.DrillSession.Cell::marker)
                    .findFirst()
                    .orElseThrow()
                    .glyph();
            session.act("key|" + (Integer.parseInt(glyph) - 1));
        }

        assertThat(signals).containsExactly("training 2", "training:my:keys 2");
        assertThat(energies.summary(ANA)).isEqualTo("Chi 4/100");
    }
}
