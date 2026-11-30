package net.ofatech.helixcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * The moves ability kits are built from: pulling and swinging on a rope, powered flight, effects, and finding
 * who a player is looking at. All of it runs on the server, so it is tuned and capped in one place. Get it with
 * {@link HelixCoreApi#movement()}; the ready-made abilities in {@code api.kit} use it for you.
 */
public interface MovementApi {

    /**
     * How a player flies while flight is on.
     *
     * @param speed fly speed as a multiple of the game's own; 1 is normal
     * @param breaksBlocks whether flying fast into blocks breaks them; the player also needs the permission node
     *     {@code ofatech.helixcore.flight.break}
     * @param landingRadius how far a hard landing hits around the player; zero for no impact
     * @param landingDamage the damage of a hard landing to everything in the radius except the player
     * @param landingEffect the particle effect of a hard landing; empty for none
     */
    record Flight(
            double speed, boolean breaksBlocks, double landingRadius, double landingDamage, String landingEffect) {

        public Flight {
            if (speed <= 0 || landingRadius < 0 || landingDamage < 0 || landingEffect == null) {
                throw new DomainException("Flight needs a speed above zero and no negative landing values");
            }
        }
    }

    /**
     * Throws the player toward the block they look at, like a grappling hook reeling in.
     *
     * @param player the player
     * @param range how far the hook reaches, in blocks
     * @param speed how fast they are thrown, in blocks per second
     * @return whether there was a block to hook
     */
    boolean pull(PlayerId player, double range, double speed);

    /**
     * Ties the player to the block they look at with a rope as long as their distance to it, so they swing under
     * it until {@link #release}.
     *
     * @param player the player
     * @param range how far the rope reaches, in blocks
     * @return whether there was a block to hold on to
     */
    boolean swing(PlayerId player, double range);

    /** Lets go of the rope; does nothing if the player holds none. */
    void release(PlayerId player);

    /**
     * Turns powered flight on or off. While it is on the player takes no fall damage.
     *
     * @param player the player
     * @param flight how they fly, or empty to stop
     */
    void fly(PlayerId player, Optional<Flight> flight);

    /**
     * Lifts the creature or player the player looks at and holds it in front of them wherever they look, until
     * {@link #hurl}. Grabbing again lets the first go, and grabbing what another player holds takes it from
     * them. Players a hit of the holder would not hurt, such as their group, are not lifted. The hold breaks if
     * what is held dies or ends up more than 40 blocks from where it should be.
     *
     * @param player the player
     * @param range how far away it can be grabbed, in blocks
     * @param distance how far in front of the player it is held, in blocks
     * @return whether something was grabbed
     */
    boolean grab(PlayerId player, double range, double distance);

    /**
     * Throws what the player holds the way they look. Does nothing if they hold nothing. Sweeping the aim
     * just before letting go throws it the way of the sweep instead, if that is faster. Thrown at 12 blocks a
     * second or more, it is hurt by the first wall or ground that stops it, the more the faster it went.
     *
     * @param player the player
     * @param speed how fast, in blocks per second; zero just lets go, unless the aim was swept
     */
    void hurl(PlayerId player, double speed);

    /**
     * Shows a particle effect at the player, for everyone nearby.
     *
     * @param player the player
     * @param effect the id of one of the game's particle effects
     */
    void particles(PlayerId player, String effect);

    /**
     * @param player the player
     * @param range how far to look, in blocks
     * @return the player they are looking at, if any
     */
    Optional<PlayerId> lookedAt(PlayerId player, double range);
}
