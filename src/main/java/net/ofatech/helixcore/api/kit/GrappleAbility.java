package net.ofatech.helixcore.api.kit;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;

/**
 * A grappling hook, ready to register. Subclass it to add a cost, a cooldown or effects.
 *
 * <pre>{@code
 * abilities.register(GrappleAbility.pull("mymod:hook", api.movement(), 30, 28));
 * abilities.register(GrappleAbility.swing("mymod:web", api.movement(), 40));
 * }</pre>
 */
public class GrappleAbility extends Ability {

    private final MovementApi movement;
    private final double range;
    private final double speed;

    /**
     * @param id the ability's id
     * @param activation {@code PRESS} reels the player in; {@code TOGGLE} holds a rope they swing on until the
     *     next press, as for web swinging
     * @param movement HelixCore's movement API
     * @param range how far the hook reaches, in blocks
     * @param speed how fast a pull throws the player, in blocks per second; unused for a swing
     */
    protected GrappleAbility(String id, Activation activation, MovementApi movement, double range, double speed) {
        super(id, activation);
        this.movement = Guard.notNull(movement, "movement");
        this.range = range;
        this.speed = speed;
    }

    public static GrappleAbility pull(String id, MovementApi movement, double range, double speed) {
        return new GrappleAbility(id, Activation.PRESS, movement, range, speed);
    }

    public static GrappleAbility swing(String id, MovementApi movement, double range) {
        return new GrappleAbility(id, Activation.TOGGLE, movement, range, 0);
    }

    @Override
    public boolean movesUser() {
        return true;
    }

    @Override
    public void onUse(PlayerId player, AbilityUse use) {
        switch (use.kind()) {
            case PRESSED -> movement.pull(player, range, speed);
            case TOGGLED_ON -> movement.swing(player, range);
            case TOGGLED_OFF -> movement.release(player);
        }
    }
}
