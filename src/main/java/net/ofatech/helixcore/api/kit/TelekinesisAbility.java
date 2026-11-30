package net.ofatech.helixcore.api.kit;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;

/**
 * Telekinesis as a ready-made ability: switch it on while looking at a creature or a player to lift it and hold
 * it in front of you, wherever you look; switch it off to throw it the way you look.
 *
 * <pre>{@code
 * abilities.register(new TelekinesisAbility("mymod:telekinesis", api.movement(), 20, 4, 25));
 * }</pre>
 *
 * Override {@link #cost()}, {@link #cooldown} and the rest as for any ability.
 */
public class TelekinesisAbility extends Ability {

    private final MovementApi movement;
    private final double range;
    private final double distance;
    private final double throwSpeed;
    private net.ofatech.helixcore.api.AbilitiesApi abilities;

    /**
     * @param id the ability's id
     * @param movement HelixCore's movement API
     * @param range how far away something can be grabbed, in blocks
     * @param distance how far in front of the player it is held, in blocks
     * @param throwSpeed how fast it is thrown when let go, in blocks per second; zero just drops it
     */
    public TelekinesisAbility(String id, MovementApi movement, double range, double distance, double throwSpeed) {
        super(id, Activation.TOGGLE);
        this.movement = Guard.notNull(movement, "movement");
        this.range = range;
        this.distance = distance;
        this.throwSpeed = throwSpeed;
    }

    /**
     * Lets the ability switch itself back off when a grab catches nothing; without it the next press throws
     * nothing and only then is the ability ready again.
     *
     * @return this ability
     */
    public TelekinesisAbility switchingOffWith(net.ofatech.helixcore.api.AbilitiesApi abilities) {
        this.abilities = abilities;
        return this;
    }

    @Override
    public void onUse(PlayerId player, AbilityUse use) {
        if (use.kind() == AbilityUse.Kind.TOGGLED_ON) {
            if (!movement.grab(player, range, distance) && abilities != null) {
                // Nothing was caught: the ability goes back off, so the next press grabs again.
                abilities.switchOff(player, id());
            }
        } else {
            movement.hurl(player, throwSpeed);
        }
    }
}
