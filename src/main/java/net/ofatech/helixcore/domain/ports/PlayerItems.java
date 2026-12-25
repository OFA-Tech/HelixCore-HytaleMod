package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;

/** The items a player carries in the game's own inventory. A player who is not in a world carries nothing. */
public interface PlayerItems {

    /**
     * @param player the player
     * @return the ids of the items in their armour slots
     */
    Set<String> worn(PlayerId player);

    /**
     * @param player the player
     * @return the id of the item in their hand, if any
     */
    Optional<String> held(PlayerId player);

    /**
     * Takes the item out of the player's hand.
     *
     * @param player the player
     * @return the item, or empty if their hand was empty
     */
    Optional<Stored> takeHeld(PlayerId player);

    /**
     * @param player the player
     * @param slot an inventory slot, counted over the hotbar and then the storage
     * @return the id of the item there, if any
     */
    Optional<String> bag(PlayerId player, int slot);

    /**
     * Takes the item out of an inventory slot.
     *
     * @param player the player
     * @param slot an inventory slot, counted over the hotbar and then the storage
     * @return the item, or empty if the slot was empty
     */
    Optional<Stored> takeBag(PlayerId player, int slot);

    /**
     * Gives an item back to the player.
     *
     * @param player the player
     * @param item the item
     * @return whether it was given; {@code false}, for example with a full inventory, leaves the item where it was
     */
    boolean give(PlayerId player, Stored item);

    /**
     * @return how many of an item the player carries, in their hands and their bag
     */
    default int count(PlayerId player, String itemId) {
        return 0;
    }

    /**
     * Ages the items a player carries: one seen for the first time is marked with the day, and one that has
     * been marked long enough becomes what it turns into.
     *
     * @param rules what ages, by item id in lower case
     * @param today the day of the world
     * @return how many stacks turned
     */
    default int age(
            PlayerId player,
            java.util.Map<String, net.ofatech.helixcore.domain.model.need.Aging.OfItem> rules,
            long today) {
        return 0;
    }

    /**
     * Takes items from what the player carries: all of them or none.
     *
     * @return whether they were taken
     */
    default boolean take(PlayerId player, String itemId, int count) {
        return false;
    }

    /**
     * Takes several items in one step: all of them or none.
     *
     * @return whether they were taken
     */
    default boolean takeAll(PlayerId player, List<ItemCost> items) {
        return items.stream().allMatch(item -> count(player, item.itemId()) >= item.count())
                && items.stream().allMatch(item -> take(player, item.itemId(), item.count()));
    }

    /**
     * Gives items by their id, such as those taken for something that did not happen after all.
     *
     * @return whether all were given
     */
    default boolean giveAll(PlayerId player, List<ItemCost> items) {
        return false;
    }
}
