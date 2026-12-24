package net.ofatech.helixcore.application.ability;

import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.kit.FlightAbility;
import net.ofatech.helixcore.api.kit.ScriptedAbility;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Form;

/**
 * Whether a player can fly by their own means, now or by using something they have. An ability made in code counts
 * only if it is a {@link FlightAbility}: what other code does cannot be seen from here.
 */
public final class FlightPowers {

    private final Predicate<PlayerId> flying;
    private final ToDoubleFunction<PlayerId> flight;
    private final AbilityService abilities;
    private final BiPredicate<PlayerId, Cost> canPay;
    private final Function<String, Optional<Form>> form;
    private final String trait;

    /**
     * @param flying whether powered flight is on
     * @param flight a player's value of the flight trait
     * @param canPay whether a player can pay a cost now, or will once an energy has come back
     * @param form a registered form by its id
     * @param trait the id of the flight trait
     */
    public FlightPowers(
            Predicate<PlayerId> flying,
            ToDoubleFunction<PlayerId> flight,
            AbilityService abilities,
            BiPredicate<PlayerId, Cost> canPay,
            Function<String, Optional<Form>> form,
            String trait) {
        this.flying = flying;
        this.flight = flight;
        this.abilities = abilities;
        this.canPay = canPay;
        this.form = form;
        this.trait = trait;
    }

    /** Never waits for another thread when it is asked on the thread of the player's world. */
    public boolean canFly(PlayerId player) {
        return flying.test(player)
                || flight.applyAsDouble(player) > 0
                || abilities.usable(player, this::flies).stream()
                        .anyMatch(ability -> ability.cost()
                                .map(cost -> canPay.test(player, cost))
                                .orElse(true));
    }

    private boolean flies(Ability ability) {
        return ability instanceof FlightAbility
                || ability instanceof ScriptedAbility scripted
                        && scripted.uses().stream().anyMatch(this::flies);
    }

    private boolean flies(List<Action> actions) {
        return actions.stream().anyMatch(this::flies);
    }

    private boolean flies(Action action) {
        return switch (action) {
            case Action.Bonus bonus -> bonus.traitId().equals(trait) && bonus.value() > 0;
            case Action.Status status ->
                status.target() == Action.Target.SELF && status.traitId().equals(trait) && status.value() > 0;
            case Action.EnterForm enter ->
                form.apply(enter.formId()).stream()
                        .flatMap(entered -> entered.gives().stream())
                        .anyMatch(given -> given instanceof Contribution.TraitBonus bonus
                                && bonus.traitId().equals(trait)
                                && bonus.value() > 0);
            case Action.If either -> flies(either.then()) && flies(either.otherwise());
            case Action.Repeat repeat -> flies(repeat.actions());
            case Action.After after -> flies(after.actions());
            default -> false;
        };
    }
}
