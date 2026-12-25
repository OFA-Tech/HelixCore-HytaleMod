package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** Powers are given after a service's lock: by then the player may be gone. */
class LateGiveTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final List<Object> set = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private <T> T port(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getName().equals("set")) {
                set.add(args[1]);
            }
            return method.getReturnType() == boolean.class ? (Object) false : null;
        });
    }

    private static <S> StateStore<S> memory(S empty) {
        return new StateStore<>() {
            private S saved = empty;

            @Override
            public S load(PlayerId player) {
                return saved;
            }

            @Override
            public void save(PlayerId player, S state) {
                saved = state;
            }
        };
    }

    @Test
    void aChoiceMadeJustBeforeTheyLeftGivesNothingAfter() {
        ChoiceService choices = new ChoiceService(
                TestTables.fresh(), memory(Choice.State.EMPTY), port(PowersApi.class), (player, signal) -> {});
        choices.register(new Choice("class", "demo:mage", "Mage", true, List.of()));

        try (var _ = Later.hold()) {
            choices.choose(ANA, "demo:mage");
            choices.forget(ANA);
        }

        assertThat(set).isEmpty();
    }

    @Test
    void levelsGainedJustBeforeTheyLeftGiveNothingAfter() {
        LevelService levels = new LevelService(
                TestTables.fresh(), memory(Leveling.State.EMPTY), port(PowersApi.class), port(ProgressApi.class));

        try (var _ = Later.hold()) {
            levels.addXp(ANA, 100_000);
            levels.forget(ANA);
        }

        assertThat(set).isEmpty();
    }
}
