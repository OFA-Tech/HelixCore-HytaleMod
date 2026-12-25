package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.domain.model.action.Action;
import org.junit.jupiter.api.Test;

class WorldActionsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final List<String> done = new ArrayList<>();
    private boolean allowed;

    private final WorldActions actions = new WorldActions(
            player -> allowed,
            (MovementApi) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[] {MovementApi.class}, (proxy, method, args) -> {
                        done.add(method.getName() + Arrays.toString(args).replace(ANA.toString(), "Ana"));
                        return method.getReturnType() == boolean.class ? true : null;
                    }),
            (player, construct) -> done.add("build " + construct.blockId()),
            (player, design) -> done.add("design " + design.blockId()));

    private final Action wall = new Action.Construct(Action.Shape.WALL, "Rock_Stone", 3, Duration.ofSeconds(10));
    private final Action design = new Action.Design("Rock_Stone", Duration.ofSeconds(10));

    @Test
    void onlyWhoMayBuildBuilds() {
        actions.accept(ANA, wall);
        actions.accept(ANA, design);
        assertThat(done).isEmpty();

        allowed = true;
        actions.accept(ANA, wall);
        actions.accept(ANA, design);
        assertThat(done).containsExactly("build Rock_Stone", "design Rock_Stone");
    }

    @Test
    void grabAndHurlReachTheMovementWithTheirNumbers() {
        actions.accept(ANA, new Action.Grab(20, 4));
        actions.accept(ANA, new Action.Hurl(25));

        assertThat(done).containsExactly("grab[Ana, 20.0, 4.0]", "hurl[Ana, 25.0]");
    }
}
