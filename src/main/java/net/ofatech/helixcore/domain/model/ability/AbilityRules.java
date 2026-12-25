package net.ofatech.helixcore.domain.model.ability;

import java.time.Instant;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** Decides whether a key press may use an ability, and what the use changes. Pure: it reads no clock or store. */
public final class AbilityRules {

    private AbilityRules() {}

    /**
     * Uses an ability once.
     *
     * @param ability the ability
     * @param instance the player's current state of it
     * @param energy how much the player has of the resource the ability costs; ignored if it costs nothing
     * @param now the moment of the press
     * @return the use, or {@code Ability.OnCooldown} / {@code Ability.NotEnoughEnergy}
     */
    public static Result<AbilityUse> use(Ability ability, AbilityInstance instance, double energy, Instant now) {
        return use(ability, instance, energy, now, ability.cost());
    }

    /**
     * The same, for a use whose cost is not the ability's plain one, such as a charge released at a tier.
     *
     * @param cost what this use costs
     */
    public static Result<AbilityUse> use(
            Ability ability, AbilityInstance instance, double energy, Instant now, Optional<Cost> cost) {
        return use(
                ability.id(),
                ability.activation(),
                instance,
                energy,
                now,
                cost,
                ability.cooldown(instance),
                ability.dailyUses(),
                ability.maxMastery());
    }

    /** As above, with what the ability says about itself already asked, for a caller that holds a lock. */
    public static Result<AbilityUse> use(
            String id,
            Activation activation,
            AbilityInstance instance,
            double energy,
            Instant now,
            Optional<Cost> cost,
            java.time.Duration cooldown,
            int limit,
            double maxMastery) {
        if (instance.toggled()) {
            // Turning off is always allowed, so a player without energy is never stuck with a toggle on.
            AbilityInstance off = new AbilityInstance(
                    instance.mastery(),
                    now.plus(cooldown),
                    false,
                    instance.mode(),
                    instance.usesDay(),
                    instance.uses());
            return Result.success(new AbilityUse(off, AbilityUse.Kind.TOGGLED_OFF, Optional.empty()));
        }
        if (now.isBefore(instance.cooldownUntil())) {
            return Result.failure(Error.conflict(
                    "Ability.OnCooldown",
                    Text.key("helixcore.refusal.ability_on_cooldown", "{name} is on cooldown.")
                            .with("name", id)));
        }
        long day = Math.floorDiv(now.getEpochSecond(), 86_400L);
        if (limit > 0 && instance.usesOn(day) >= limit) {
            return Result.failure(Error.conflict(
                    "Ability.DailyLimit",
                    Text.key("helixcore.refusal.ability_daily_limit", "{name} can be used {limit} time(s) a day.")
                            .with("name", id, "limit", limit)));
        }
        if (cost.isPresent() && energy < cost.get().amount()) {
            return Result.failure(Error.conflict(
                    "Ability.NotEnoughEnergy",
                    Text.key("helixcore.refusal.ability_not_enough_energy", "{name} needs {amount} {resource}.")
                            .with(
                                    "name",
                                    id,
                                    "amount",
                                    cost.get().amount(),
                                    "resource",
                                    cost.get().resource())));
        }
        double mastery = Math.min(maxMastery, instance.mastery() + 1);
        boolean toggle = activation == Activation.TOGGLE;
        // Uses are only counted for an ability that has a limit, so the others keep the state they had.
        long usesDay = limit > 0 ? day : instance.usesDay();
        int uses = limit > 0 ? instance.usesOn(day) + 1 : instance.uses();
        AbilityInstance used = new AbilityInstance(
                mastery,
                toggle ? instance.cooldownUntil() : now.plus(cooldown),
                toggle,
                instance.mode(),
                usesDay,
                uses);
        return Result.success(
                new AbilityUse(used, toggle ? AbilityUse.Kind.TOGGLED_ON : AbilityUse.Kind.PRESSED, cost));
    }
}
