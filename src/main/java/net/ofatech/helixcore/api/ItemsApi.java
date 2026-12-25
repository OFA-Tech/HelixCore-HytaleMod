package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.item.AccessorySlot;
import net.ofatech.helixcore.domain.model.item.ItemPower;

/**
 * Items as a source of powers, and accessory slots: extra equipment slots next to the game's armour. Get it with
 * {@link HelixCoreApi#items()}.
 *
 * <pre>{@code
 * items.register(new AccessorySlot("ring", "Ring", 2));
 * items.fit("mymod:power_ring", "ring");
 * items.register(new ItemPower("mymod:power_ring", ItemPower.Where.ACCESSORY,
 *         List.of(new Contribution.EnergyAccess("willpower"), new Contribution.AbilityGrant("mymod:construct"))));
 * }</pre>
 */
public interface ItemsApi {

    /**
     * Registers what an item gives; an item can have several powers, for example one worn and one held.
     *
     * @param power the power
     */
    void register(ItemPower power);

    /**
     * Registers a kind of accessory slot; registering the same id again replaces it. Items already in slots that
     * no longer exist stay saved and can still be taken out.
     *
     * @param slot the kind of slot
     */
    default void register(AccessorySlot slot) {
        register(HelixCoreApi.UNNAMED_MOD, 0, slot);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param slot what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, AccessorySlot slot);

    /**
     * Lets an item go in a kind of accessory slot. An item that fits no kind cannot be an accessory.
     *
     * @param itemId the game's id of the item
     * @param slotId the kind of slot
     */
    void fit(String itemId, String slotId);

    /**
     * @return the kinds of accessory slot, in id order
     */
    List<AccessorySlot> slots();

    /**
     * @param player the player
     * @return the id of the item in each of their filled accessory slots, by slot key such as {@code ring#0}
     */
    Map<String, String> accessories(PlayerId player);

    /**
     * @param player the player
     * @return the ids of the items kept for them because their inventory had no room; each is handed back once there
     *     is room
     */
    default List<String> waiting(PlayerId player) {
        return List.of();
    }

    /**
     * Moves the item in the player's hand into an accessory slot.
     *
     * @param player the player
     * @param slotId the kind of slot
     * @param index which slot of that kind, from 0
     * @return the id of the item now in the slot, or {@code Accessory.NoSuchSlot}, {@code Accessory.EmptyHand},
     *     {@code Accessory.DoesNotFit}, {@code Accessory.SlotTaken} or
     *     {@code Accessory.Busy} while an earlier move of theirs is not done
     */
    Result<String> equip(PlayerId player, String slotId, int index);

    /**
     * Gives the item in an accessory slot back to the player.
     *
     * @param player the player
     * @param slotKey the slot's key, such as {@code ring#0}
     * @return the id of the item given back, or {@code Accessory.EmptySlot}, {@code Accessory.CannotGive} or {@code Accessory.Busy}
     */
    Result<String> unequip(PlayerId player, String slotKey);

    /**
     * Registers how an item can be made better. See {@link net.ofatech.helixcore.domain.model.item.ItemUpgrade}.
     *
     * @param upgrade the upgrade; one for the same item replaces the first
     */
    default void register(net.ofatech.helixcore.domain.model.item.ItemUpgrade upgrade) {
        register(HelixCoreApi.UNNAMED_MOD, 0, upgrade);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param upgrade what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, net.ofatech.helixcore.domain.model.item.ItemUpgrade upgrade);
}
