package net.ofatech.helixcore.domain.model.progress;

import java.util.List;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.action.Action;

/**
 * Something a shop sells: the buyer pays an energy used as a currency and the actions run for them.
 *
 * @param id unique id, for example {@code mymod:healing-potion}
 * @param name the name players see
 * @param price what it costs
 * @param gives what happens for the buyer, for example an item given or an option unlocked
 * @param needs what the buyer must be at the moment of buying
 */
public record Offer(String id, String name, Cost price, List<Action> gives, List<Requirement> needs) {

    /** An offer anyone who can pay may buy. */
    public Offer(String id, String name, Cost price, List<Action> gives) {
        this(id, name, price, gives, List.of());
    }

    public Offer {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notNull(price, "price");
        gives = List.copyOf(Guard.notNull(gives, "gives"));
        needs = List.copyOf(Guard.notNull(needs, "needs"));
    }
}
