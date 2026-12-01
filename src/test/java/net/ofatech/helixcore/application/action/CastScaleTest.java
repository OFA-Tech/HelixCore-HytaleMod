package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.domain.model.action.Action;
import org.junit.jupiter.api.Test;

/** An actions API that does not know casting still does what a cast says, at once. */
class CastScaleTest {

    @Test
    void theDefaultCastRunsTheActionsAtOnce() {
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
        plain.cast(PlayerId.of(UUID.randomUUID()), "fire", Duration.ofSeconds(2), spell);
        assertThat(ran).containsExactly(spell);
    }
}
