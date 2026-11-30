package net.ofatech.helixcore.domain.model.ability;

import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * Items something costs: reagents for a spell, an offering for a rite. They are taken from what the player
 * carries.
 *
 * @param itemId the game's id of the item
 * @param count how many
 */
public record ItemCost(String itemId, int count) {

    public ItemCost {
        Guard.notBlank(itemId, "itemId");
        if (count < 1) {
            throw new DomainException("An item cost is at least one " + itemId);
        }
    }
}
