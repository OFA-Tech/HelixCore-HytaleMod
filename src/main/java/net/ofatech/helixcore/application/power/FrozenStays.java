package net.ofatech.helixcore.application.power;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.ActionWorld;
import net.ofatech.helixcore.domain.ports.Places;
import net.ofatech.helixcore.domain.ports.Traveller;

/**
 * HelixCore moves no frozen player. The server only puts one back after the fact, which is too late for a fee
 * paid or an instance started. What another player's power does to them is refused where the game finds its
 * targets.
 */
public final class FrozenStays {

    private final Predicate<UUID> frozen;

    public FrozenStays(Predicate<UUID> frozen) {
        this.frozen = frozen;
    }

    private boolean stays(PlayerId player) {
        return frozen.test(player.value());
    }

    public MovementApi movement(MovementApi moves) {
        return new MovementApi() {
            @Override
            public boolean pull(PlayerId player, double range, double speed) {
                return !stays(player) && moves.pull(player, range, speed);
            }

            @Override
            public boolean swing(PlayerId player, double range) {
                return !stays(player) && moves.swing(player, range);
            }

            @Override
            public void release(PlayerId player) {
                moves.release(player);
            }

            @Override
            public void fly(PlayerId player, Optional<Flight> flight) {
                moves.fly(player, flight);
            }

            @Override
            public boolean grab(PlayerId player, double range, double distance) {
                return moves.grab(player, range, distance);
            }

            @Override
            public void hurl(PlayerId player, double speed) {
                moves.hurl(player, speed);
            }

            @Override
            public void particles(PlayerId player, String effect) {
                moves.particles(player, effect);
            }

            @Override
            public Optional<PlayerId> lookedAt(PlayerId player, double range) {
                return moves.lookedAt(player, range);
            }
        };
    }

    /** A journey that is not begun is one whose fee is given back. */
    public Traveller traveller(Traveller journeys) {
        return (player, to) -> !stays(player) && journeys.send(player, to);
    }

    public ActionWorld actions(ActionWorld world) {
        return new ActionWorld() {
            @Override
            public void run(PlayerId player, Action action) {
                boolean moving = action instanceof Action.Launch
                        || action instanceof Action.EnterInstance
                        || action instanceof Action.LeaveInstance;
                if (!moving || !stays(player)) {
                    world.run(player, action);
                }
            }

            @Override
            public void instance(PlayerId player, Action action, Consumer<Boolean> done) {
                if (stays(player)) {
                    done.accept(false);
                } else {
                    world.instance(player, action, done);
                }
            }
        };
    }

    public Places places(Places places) {
        return new Places() {
            @Override
            public Optional<Home.Spot> where(PlayerId player) {
                return places.where(player);
            }

            @Override
            public void move(PlayerId player, Home.Spot to) {
                if (!stays(player)) {
                    places.move(player, to);
                }
            }
        };
    }
}
