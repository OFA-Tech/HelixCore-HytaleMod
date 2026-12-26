package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.ActionWorld;
import net.ofatech.helixcore.domain.ports.Places;
import org.junit.jupiter.api.Test;

class FrozenStaysTest {

    private final PlayerId ana = PlayerId.of(UUID.randomUUID());
    private final PlayerId bo = PlayerId.of(UUID.randomUUID());
    private final FrozenStays stays = new FrozenStays(ana.value()::equals);
    private final List<String> done = new ArrayList<>();

    private final MovementApi moves = new MovementApi() {
        public boolean pull(PlayerId player, double range, double speed) {
            return done.add("pull " + name(player));
        }

        public boolean swing(PlayerId player, double range) {
            return done.add("swing " + name(player));
        }

        public void release(PlayerId player) {
            done.add("release " + name(player));
        }

        public void fly(PlayerId player, Optional<Flight> flight) {
            done.add("fly " + name(player));
        }

        public boolean grab(PlayerId player, double range, double distance) {
            return done.add("grab " + name(player));
        }

        public void hurl(PlayerId player, double speed) {
            done.add("hurl " + name(player));
        }

        public void particles(PlayerId player, String effect) {
            done.add("particles " + name(player));
        }

        public Optional<PlayerId> lookedAt(PlayerId player, double range) {
            return Optional.of(bo);
        }
    };

    private final ActionWorld world = new ActionWorld() {
        public void run(PlayerId player, Action action) {
            done.add(action.getClass().getSimpleName() + " " + name(player));
        }
    };

    private String name(PlayerId player) {
        return player.equals(ana) ? "ana" : "bo";
    }

    @Test
    void aFrozenPlayerNeitherPullsNorSwings() {
        MovementApi still = stays.movement(moves);

        assertThat(still.pull(ana, 10, 1)).isFalse();
        assertThat(still.swing(ana, 10)).isFalse();
        assertThat(still.pull(bo, 10, 1)).isTrue();
        assertThat(still.swing(bo, 10)).isTrue();
        assertThat(done).containsExactly("pull bo", "swing bo");
    }

    @Test
    void theOtherMovesStillReachTheGame() {
        MovementApi still = stays.movement(moves);

        still.release(ana);
        still.fly(ana, Optional.empty());
        still.grab(ana, 10, 2);
        still.hurl(ana, 5);
        still.particles(ana, "Smoke");

        assertThat(still.lookedAt(ana, 10)).contains(bo);
        assertThat(done).containsExactly("release ana", "fly ana", "grab ana", "hurl ana", "particles ana");
    }

    @Test
    void aFrozenPlayerStartsNoJourney() {
        assertThat(stays.traveller((player, to) -> done.add("sent")).send(ana, null))
                .isFalse();
        assertThat(done).isEmpty();
        assertThat(stays.traveller((player, to) -> done.add("sent")).send(bo, null))
                .isTrue();
    }

    @Test
    void aFrozenPlayerIsNotLaunched() {
        stays.actions(world).run(ana, new Action.Launch(1, 1));
        stays.actions(world).run(bo, new Action.Launch(1, 1));

        assertThat(done).containsExactly("Launch bo");
    }

    @Test
    void aFrozenPlayerEntersAndLeavesNoInstanceAndTheAnswerSaysSo() {
        List<Boolean> answers = new ArrayList<>();

        stays.actions(world).instance(ana, new Action.EnterInstance("cave"), answers::add);
        stays.actions(world).instance(ana, new Action.LeaveInstance(), answers::add);
        stays.actions(world).run(ana, new Action.LeaveInstance());

        assertThat(answers).containsExactly(false, false);
        assertThat(done).isEmpty();

        stays.actions(world).instance(bo, new Action.LeaveInstance(), answers::add);
        assertThat(done).containsExactly("LeaveInstance bo");
        assertThat(answers).containsExactly(false, false, true);
    }

    @Test
    void aFrozenPlayerIsNotMovedOutOfAHome() {
        Places places = stays.places(new Places() {
            public Optional<Home.Spot> where(PlayerId player) {
                return Optional.empty();
            }

            public void move(PlayerId player, Home.Spot to) {
                done.add("moved " + name(player));
            }
        });

        places.move(ana, null);
        places.move(bo, null);

        assertThat(done).containsExactly("moved bo");
    }
}
