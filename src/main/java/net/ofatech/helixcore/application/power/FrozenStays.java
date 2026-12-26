package net.ofatech.helixcore.application.power;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.Waypoint;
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

    public static final Error FROZEN =
            Error.conflict("Frozen", Text.key("helixcore.refusal.frozen", "You are frozen and can't move."));

    // A held key asks again and again.
    private static final Duration QUIET = Duration.ofSeconds(3);

    private final Consumer<PlayerId> tell;
    private final Clock clock;
    private final Map<UUID, Instant> told = new ConcurrentHashMap<>();

    public FrozenStays(Predicate<UUID> frozen, Consumer<PlayerId> tell, Clock clock) {
        this.frozen = frozen;
        this.tell = tell;
        this.clock = clock;
    }

    /** Whether the player has not just been told; counts as telling them. */
    public boolean newsTo(PlayerId player) {
        Instant now = clock.instant();
        boolean[] news = {false};
        told.compute(player.value(), (id, last) -> {
            news[0] = last == null || !now.isBefore(last.plus(QUIET));
            return news[0] ? now : last;
        });
        return news[0];
    }

    private boolean refused(PlayerId player) {
        boolean stays = stays(player);
        if (stays && newsTo(player)) {
            tell.accept(player);
        }
        return stays;
    }

    private boolean stays(PlayerId player) {
        return frozen.test(player.value());
    }

    public MovementApi movement(MovementApi moves) {
        return new MovementApi() {
            @Override
            public boolean pull(PlayerId player, double range, double speed) {
                return !refused(player) && moves.pull(player, range, speed);
            }

            @Override
            public boolean swing(PlayerId player, double range) {
                return !refused(player) && moves.swing(player, range);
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
                return !refused(player) && moves.grab(player, range, distance);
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

    /** Asked before a use is paid for. */
    public Optional<Error> holdsBack(PlayerId player, Ability ability) {
        return ability.movesUser() && stays(player) ? Optional.of(FROZEN) : Optional.empty();
    }

    /** A journey that is not begun is one whose fee is given back. */
    public Traveller traveller(Traveller journeys) {
        return new Traveller() {
            @Override
            public boolean send(PlayerId player, Waypoint to) {
                return !stays(player) && journeys.send(player, to);
            }

            @Override
            public Optional<Error> held(PlayerId player) {
                return stays(player) ? Optional.of(FROZEN) : journeys.held(player);
            }
        };
    }

    public ActionWorld actions(ActionWorld world) {
        return new ActionWorld() {
            @Override
            public void run(PlayerId player, Action action) {
                boolean moving = action instanceof Action.Launch
                        || action instanceof Action.EnterInstance
                        || action instanceof Action.LeaveInstance;
                if (!moving || !refused(player)) {
                    world.run(player, action);
                }
            }

            @Override
            public boolean holds(PlayerId player) {
                return stays(player);
            }

            @Override
            public void instance(PlayerId player, Action action, Consumer<Boolean> done) {
                if (refused(player)) {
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
