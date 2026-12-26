package net.ofatech.helixcore.application.need;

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
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.need.Affliction;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** An affliction that wears off, and one that is still there after a restart. */
class AfflictionServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private Instant now = Instant.parse("2026-12-01T12:00:00Z");
    private final Map<PlayerId, Affliction.State> saved = new HashMap<>();
    private final List<String> warned = new ArrayList<>();

    private AfflictionService server() {
        var afflictions = new AfflictionService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public Affliction.State load(PlayerId player) {
                        return saved.getOrDefault(player, Affliction.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Affliction.State state) {
                        saved.put(player, state);
                    }
                },
                (PowersApi) Proxy.newProxyInstance(
                        getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (p, m, args) -> null),
                (player, actions) -> {},
                (player, title, body) -> warned.add(body),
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
        afflictions.register(new Affliction(
                "ale",
                "Ale",
                List.of(
                        new Affliction.Stage("Drunk", Duration.ZERO, "Your head spins.", List.of(), List.of(), false),
                        new Affliction.Stage("Sober", Duration.ofMinutes(5), "", List.of(), List.of(), true))));
        return afflictions;
    }

    @Test
    void anAfflictionWearsOffWhenItsLastStageEndsIt() {
        var afflictions = server();
        afflictions.load(ANA);
        afflictions.afflict(ANA, "ale");

        now = now.plus(Duration.ofMinutes(5));
        afflictions.tick();

        assertThat(afflictions.stage(ANA, "ale")).isEmpty();
        assertThat(saved.get(ANA).since()).isEmpty();
    }

    @Test
    void anAfflictionIsStillThereAfterARestartAndIsNotAnnouncedAgain() {
        var before = server();
        before.load(ANA);
        before.afflict(ANA, "ale");
        warned.clear();

        var after = server();
        after.load(ANA);

        assertThat(after.stage(ANA, "ale").map(Affliction.Stage::name)).contains("Drunk");
        assertThat(warned).isEmpty();
    }
}
