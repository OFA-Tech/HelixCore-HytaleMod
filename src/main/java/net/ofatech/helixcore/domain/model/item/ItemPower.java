package net.ofatech.helixcore.domain.model.item;

import java.util.List;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * What an item gives the player who carries it in the right place: a suit that grants flight while worn, a ring
 * that gives an energy while in a ring slot, a sword that makes its holder stronger.
 *
 * @param itemId the game's id of the item
 * @param where where the item must be for it to count
 * @param gives what the player has while it is there
 */
public record ItemPower(String itemId, Where where, List<Contribution> gives) {

    /** Where an item must be for its power to count. */
    public enum Where {
        /** In the hand. */
        HELD,
        /** In an armour slot. */
        WORN,
        /** In one of HelixCore's accessory slots. */
        ACCESSORY,
        /** Any of the three. */
        ANY
    }

    public ItemPower {
        Guard.notBlank(itemId, "itemId");
        Guard.notNull(where, "where");
        gives = List.copyOf(Guard.notNull(gives, "gives"));
    }
}
