package net.ofatech.helixcore.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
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
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.need.AfflictionService;
import net.ofatech.helixcore.application.need.AgingService;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.application.power.MeterService;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.need.Affliction;
import net.ofatech.helixcore.domain.model.need.Aging;
import net.ofatech.helixcore.domain.model.power.Meter;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** One step that fails in a round costs nobody else theirs, and is still thrown for the log. */
class FailingStepTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final List<Action> XP = List.of(new Action.Xp(1));

    private Instant now = Instant.parse("2026-12-25T12:00:00Z");
    private final Clock clock = new Clock() {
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
    };
    private final List<PlayerId> acted = new ArrayList<>();
    /** Fails the first time only, whoever's turn that is. */
    private final BiConsumer<PlayerId, List<Action>> actions = (player, done) -> {
        acted.add(player);
        if (acted.size() == 1) {
            throw new IllegalStateException("broken action");
        }
    };

    private static <S> StateStore<S> memory(S empty) {
        Map<PlayerId, S> saved = new HashMap<>();
        return new StateStore<>() {
            @Override
            public S load(PlayerId player) {
                return saved.getOrDefault(player, empty);
            }

            @Override
            public void save(PlayerId player, S state) {
                saved.put(player, state);
            }
        };
    }

    @SuppressWarnings("unchecked")
    private static <T> T port(Class<T> type, java.util.function.BiFunction<String, Object[], Object> answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Object given = answer.apply(method.getName(), args);
            if (given != null || method.getReturnType() == void.class) {
                return given;
            }
            Class<?> gives = method.getReturnType();
            return gives == double.class
                    ? (Object) 1.0
                    : gives == long.class ? (Object) 0L : gives == boolean.class ? (Object) false : null;
        });
    }

    @Test
    void anAfflictionsFailedActionCostsNobodyElseTheirs() {
        AfflictionService afflictions = new AfflictionService(
                TestTables.fresh(),
                memory(Affliction.State.EMPTY),
                port(PowersApi.class, (name, args) -> null),
                actions,
                (player, title, body) -> {},
                clock);
        afflictions.register(
                "demo",
                0,
                new Affliction(
                        "venom",
                        "Venom",
                        List.of(
                                new Affliction.Stage("Sick", Duration.ZERO, "", List.of(), List.of(), false),
                                new Affliction.Stage("Worse", Duration.ofHours(1), "", List.of(), XP, false))));
        for (PlayerId player : List.of(ANA, BO)) {
            afflictions.load(player);
            afflictions.afflict(player, "venom");
        }
        now = now.plus(Duration.ofHours(2));

        assertThatThrownBy(afflictions::tick).hasMessage("broken action");

        assertThat(acted).containsExactlyInAnyOrder(ANA, BO);
    }

    private AgingService ages(List<String> signals, String brokenAge) {
        AgingService ages = new AgingService(
                TestTables.fresh(),
                memory(Aging.State.EMPTY),
                port(PowersApi.class, (name, args) -> {
                    if (name.equals("trait") && args[1].equals(brokenAge)) {
                        throw new IllegalStateException("broken trait");
                    }
                    return name.equals("trait") ? 1.0 : null;
                }),
                port(PlayerFacts.class, (name, args) -> null),
                port(PlayerItems.class, (name, args) -> null),
                actions,
                (player, signal) -> {
                    signals.add(signal);
                    if (signals.size() == 1 && brokenAge.isEmpty()) {
                        throw new IllegalStateException("broken signal");
                    }
                },
                (player, title, body) -> {},
                null,
                Path.of("age-overrides.json"),
                null);
        for (String id : List.of("first", "second")) {
            ages.register(
                    "demo",
                    0,
                    new Aging(
                            id,
                            id,
                            Optional.empty(),
                            true,
                            Optional.empty(),
                            List.of(new Aging.Stage("Young", 0, "", List.of(), XP)),
                            List.of()));
        }
        return ages;
    }

    @Test
    void anAgesFailedSignalOrActionCostsNeitherItsActionsNorTheOtherAge() {
        List<String> signals = new ArrayList<>();
        AgingService ages = ages(signals, "");

        assertThatThrownBy(() -> ages.tick(ANA)).hasMessage("broken signal");

        assertThat(signals).hasSize(2);
        assertThat(acted).hasSize(2);
    }

    @Test
    void anAgeThatCannotBeAskedAboutCostsTheOtherNothing() {
        List<String> signals = new ArrayList<>();
        AgingService ages = ages(signals, "second");
        acted.add(BO); // so the action itself does not fail

        assertThatThrownBy(() -> ages.tick(ANA)).hasMessage("broken trait");

        assertThat(acted).containsExactly(BO, ANA);
    }

    private MeterService meters(StateStore<Resource.State> bars) {
        EnergyService energies = new EnergyService(
                TestTables.fresh(),
                port(Energy.class, (name, args) -> null),
                bars,
                (player, resource) -> true,
                (player, resource) -> false,
                clock);
        energies.register("demo", 0, new Resource("rage", "Rage", 1, 0));
        MeterService meters = new MeterService(
                TestTables.fresh(),
                energies,
                port(PowersApi.class, (name, args) -> name.equals("energies") ? Set.of("rage") : null),
                actions,
                (player, title, body) -> {},
                clock);
        meters.register(
                "demo",
                0,
                new Meter(
                        "rage",
                        Map.of("hit", 1.0),
                        1,
                        Duration.ZERO,
                        List.of(new Meter.Threshold(0, "", XP, List.of()), new Meter.Threshold(0, "", XP, List.of()))));
        return meters;
    }

    @Test
    void aBarsFailedActionCostsTheNextMarkNothing() {
        MeterService meters = meters(memory(Resource.State.EMPTY));

        assertThatThrownBy(() -> meters.onSignal(ANA, "hit", 1)).hasMessage("broken action");

        assertThat(acted).hasSize(2);
    }

    @Test
    void aBarThatCannotDrainCostsNobodyElseTheirs() {
        List<PlayerId> drained = new ArrayList<>();
        boolean[] breaks = {false};
        StateStore<Resource.State> kept = memory(Resource.State.EMPTY);
        MeterService meters = meters(new StateStore<>() {
            @Override
            public Resource.State load(PlayerId player) {
                return kept.load(player);
            }

            @Override
            public void save(PlayerId player, Resource.State state) {
                if (breaks[0]) {
                    drained.add(player);
                    if (drained.size() == 1) {
                        throw new IllegalStateException("broken drain");
                    }
                }
                kept.save(player, state);
            }
        });
        meters.load(ANA);
        meters.load(BO);
        breaks[0] = true;

        assertThatThrownBy(meters::tick).hasMessage("broken drain");

        assertThat(drained).containsExactlyInAnyOrder(ANA, BO);
    }
}
