package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.progress.TravelService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.ActionWorld;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.Places;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class FrozenStaysTest {

    private final PlayerId ana = PlayerId.of(UUID.randomUUID());
    private final PlayerId bo = PlayerId.of(UUID.randomUUID());
    private final List<String> done = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
    private Instant now = Instant.EPOCH;
    private final FrozenStays stays =
            new FrozenStays(ana.value()::equals, player -> told.add(name(player)), new Clock() {
                @Override
                public ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return this;
                }

                @Override
                public Instant instant() {
                    return now;
                }
            });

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
        still.hurl(ana, 5);
        still.particles(ana, "Smoke");

        assertThat(still.lookedAt(ana, 10)).contains(bo);
        assertThat(done).containsExactly("release ana", "fly ana", "hurl ana", "particles ana");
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
    void aRefusedMoveIsSaidToTheFrozenPlayerButNotForEveryRepeat() {
        MovementApi still = stays.movement(moves);

        still.pull(bo, 10, 1);
        assertThat(told).isEmpty();
        still.pull(ana, 10, 1);
        still.swing(ana, 10);
        stays.actions(world).run(ana, new Action.Launch(1, 1));
        assertThat(told).containsExactly("ana");

        now = now.plusSeconds(3);
        stays.actions(world).run(ana, new Action.Launch(1, 1));
        now = now.plusSeconds(3);
        stays.actions(world).instance(ana, new Action.LeaveInstance(), went -> {});
        now = now.plusSeconds(3);
        still.swing(ana, 10);
        now = now.plusSeconds(3);
        still.pull(ana, 10, 1);
        assertThat(told).containsExactly("ana", "ana", "ana", "ana", "ana");
    }

    @Test
    void aFrozenTravellerPaysNothingAndIsToldWhy() {
        List<Double> spent = new ArrayList<>();
        TravelService travel = new TravelService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public Waypoint.State load(PlayerId player) {
                        return Waypoint.State.EMPTY;
                    }

                    @Override
                    public void save(PlayerId player, Waypoint.State state) {}
                },
                stays.traveller((player, to) -> done.add("sent")),
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 100;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return spent.add(amount);
                    }
                },
                (player, signal) -> {},
                (player, title, body) -> {});
        travel.register(new Waypoint("town", "Town", "", 0, 0, 0, Optional.of(new Cost("mana", 5)), true));

        var went = travel.travel(ana, "town");

        assertThat(went.isSuccess()).isFalse();
        assertThat(went.error().code()).isEqualTo("Frozen");
        assertThat(spent).isEmpty();
        assertThat(done).isEmpty();
    }

    @Test
    void theWorldSaysWhoItHolds() {
        assertThat(stays.actions(world).holds(ana)).isTrue();
        assertThat(stays.actions(world).holds(bo)).isFalse();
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

    @Test
    void aFrozenPlayerGrabsNothing() {
        var other = PlayerId.of(java.util.UUID.randomUUID());

        assertThat(stays.movement(moves).grab(ana, 20, 4)).isFalse();
        assertThat(stays.movement(moves).grab(other, 20, 4)).isTrue();
        assertThat(done).hasSize(1);
        assertThat(told).hasSize(1);
    }

    @Test
    void anAbilityThatMovesItsUserIsHeldBackFromAFrozenPlayer() {
        var hook = net.ofatech.helixcore.api.kit.GrappleAbility.pull("demo:hook", moves, 30, 28);
        var web = net.ofatech.helixcore.api.kit.GrappleAbility.swing("demo:web", moves, 30);
        var dash = scripted("demo:dash", true);
        var heal = scripted("demo:heal", false);

        assertThat(stays.holdsBack(ana, hook)).contains(FrozenStays.FROZEN);
        assertThat(stays.holdsBack(ana, web)).contains(FrozenStays.FROZEN);
        assertThat(stays.holdsBack(ana, dash)).contains(FrozenStays.FROZEN);
        assertThat(stays.holdsBack(ana, heal)).isEmpty();
        assertThat(stays.holdsBack(PlayerId.of(java.util.UUID.randomUUID()), hook))
                .isEmpty();
    }

    private static net.ofatech.helixcore.api.kit.ScriptedAbility scripted(String id, boolean moving) {
        var spec = new net.ofatech.helixcore.api.kit.ScriptedAbility.Spec(
                id, net.ofatech.helixcore.domain.model.ability.Activation.PRESS);
        return new net.ofatech.helixcore.api.kit.ScriptedAbility(
                (net.ofatech.helixcore.api.ActionsApi) java.lang.reflect.Proxy.newProxyInstance(
                        FrozenStaysTest.class.getClassLoader(),
                        new Class<?>[] {net.ofatech.helixcore.api.ActionsApi.class},
                        (proxy, method, args) -> null),
                spec.movesUser(moving));
    }
}
