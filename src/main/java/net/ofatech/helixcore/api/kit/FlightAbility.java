package net.ofatech.helixcore.api.kit;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;

/**
 * Powered flight as a switch, ready to register: on, the player flies at the given speed, takes no fall damage,
 * and, if set up so, breaks blocks in their way and hits the ground hard. Subclass it to add a cost, a cooldown
 * or effects.
 *
 * <pre>{@code
 * abilities.register(new FlightAbility(
 *         "mymod:flight", api.movement(), new MovementApi.Flight(2.5, true, 4, 12, "Explosion_Small")));
 * }</pre>
 */
public class FlightAbility extends Ability {

    private final MovementApi movement;
    private final MovementApi.Flight flight;

    /**
     * @param id the ability's id
     * @param movement HelixCore's movement API
     * @param flight how the player flies while it is on
     */
    public FlightAbility(String id, MovementApi movement, MovementApi.Flight flight) {
        super(id, Activation.TOGGLE);
        this.movement = Guard.notNull(movement, "movement");
        this.flight = Guard.notNull(flight, "flight");
    }

    @Override
    public void onUse(PlayerId player, AbilityUse use) {
        movement.fly(player, use.kind() == AbilityUse.Kind.TOGGLED_ON ? Optional.of(flight) : Optional.empty());
    }
}
