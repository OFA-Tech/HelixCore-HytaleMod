package net.ofatech.helixcore.application.contract;

import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.duel.DuelService;

/**
 * What a hit or a kill between two players means to duels and contracts. A creature's counts as its owner's, so
 * whoever answers for it is passed here; {@code null} when nobody does.
 */
public final class CreatureDeeds {

    private final ContractService contracts;
    private final DuelService duels;

    public CreatureDeeds(ContractService contracts, DuelService duels) {
        this.contracts = contracts;
        this.duels = duels;
    }

    /**
     * @return the damage the blow may do
     */
    public float struck(UUID victim, UUID attacker, float amount, float health) {
        if (attacker == null || attacker.equals(victim)) {
            return amount;
        }
        // Before the duel hears of it: the blow that ends a duel is still part of it.
        if (amount > 0) {
            contracts.struck(PlayerId.of(attacker), PlayerId.of(victim));
        }
        return duels.onHit(PlayerId.of(victim), PlayerId.of(attacker), amount, health);
    }

    public void killed(UUID killer, UUID victim) {
        if (killer != null && !killer.equals(victim)) {
            contracts.killed(PlayerId.of(killer), PlayerId.of(victim));
        }
    }
}
