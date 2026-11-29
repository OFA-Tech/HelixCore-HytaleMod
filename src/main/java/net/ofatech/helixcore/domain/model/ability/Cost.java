package net.ofatech.helixcore.domain.model.ability;

import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * What using an ability spends.
 *
 * @param resource the energy's id, for example {@code mana}
 * @param amount how much is spent; zero or more
 */
public record Cost(String resource, double amount) {

    public Cost {
        Guard.notBlank(resource, "resource");
        if (amount < 0 || Double.isNaN(amount)) {
            throw new DomainException("A cost cannot be negative (" + resource + ": " + amount + ")");
        }
    }
}
