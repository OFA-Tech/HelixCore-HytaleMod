package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.item.ItemRules;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import org.bson.BsonDocument;

/**
 * Reads and moves the items in a player's own inventory. An item kept as an accessory is written with the game's
 * own item codec, so its durability and other data come back as they went in.
 */
public final class HytaleItems implements PlayerItems {

    private final BiConsumer<String, Throwable> errors;

    /**
     * @param errors receives what went wrong while moving an item
     */
    public HytaleItems(BiConsumer<String, Throwable> errors) {
        this.errors = errors;
    }

    @Override
    public Set<String> worn(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    Set<String> ids = new HashSet<>();
                    InventoryComponent.Armor armor =
                            store.getComponent(entity, InventoryComponent.Armor.getComponentType());
                    ItemContainer slots = armor == null ? null : armor.getInventory();
                    for (short slot = 0; slots != null && slot < slots.getCapacity(); slot++) {
                        ItemStack stack = slots.getItemStack(slot);
                        if (!ItemStack.isEmpty(stack)) {
                            ids.add(stack.getItemId());
                        }
                    }
                    return ids;
                },
                Set.of());
    }

    @Override
    public Optional<String> held(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    ItemStack stack = InventoryComponent.getItemInHand(store, entity);
                    return ItemStack.isEmpty(stack) ? Optional.<String>empty() : Optional.of(stack.getItemId());
                },
                Optional.empty());
    }

    @Override
    public Optional<Stored> takeHeld(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    try {
                        InventoryComponent.Hotbar hotbar =
                                store.getComponent(entity, InventoryComponent.Hotbar.getComponentType());
                        ItemStack stack = hotbar == null ? null : hotbar.getActiveItem();
                        if (ItemStack.isEmpty(stack)) {
                            return Optional.<Stored>empty();
                        }
                        // Written before it is removed: an item that cannot be written stays in the hand.
                        Stored stored = new Stored(
                                stack.getItemId(),
                                ItemStack.CODEC
                                        .encode(stack, com.hypixel.hytale.codec.ExtraInfo.THREAD_LOCAL.get())
                                        .asDocument()
                                        .toJson());
                        return hotbar.getInventory()
                                        .removeItemStackFromSlot((short) hotbar.getActiveSlot())
                                        .succeeded()
                                ? Optional.of(stored)
                                : Optional.<Stored>empty();
                    } catch (RuntimeException e) {
                        errors.accept("Could not take the held item of " + playerRef.getUsername(), e);
                        return Optional.<Stored>empty();
                    }
                },
                Optional.empty());
    }

    @Override
    public int count(PlayerId player, String itemId) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    ItemContainer all = InventoryComponent.getCombined(store, entity, InventoryComponent.HOTBAR_FIRST);
                    return all == null ? 0 : ItemRules.count(slots(all), itemId);
                },
                0);
    }

    // The day an ageing item was first carried, kept on the item itself so that it goes on in a chest.
    private static final String SINCE = "HelixCoreAgedSince";

    @Override
    public int age(
            PlayerId player,
            java.util.Map<String, net.ofatech.helixcore.domain.model.need.Aging.OfItem> rules,
            long today) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    try {
                        ItemContainer all =
                                InventoryComponent.getCombined(store, entity, InventoryComponent.HOTBAR_FIRST);
                        return all == null ? 0 : ItemRules.age(ageing(all), rules, today);
                    } catch (RuntimeException e) {
                        errors.accept("Could not age the items of " + playerRef.getUsername(), e);
                        return 0;
                    }
                },
                0);
    }

    @Override
    public boolean take(PlayerId player, String itemId, int count) {
        return takeAll(player, List.of(new ItemCost(itemId, count)));
    }

    @Override
    public boolean takeAll(PlayerId player, List<ItemCost> items) {
        // One task on the player's world, so nothing moves between the count and the take.
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    try {
                        ItemContainer all =
                                InventoryComponent.getCombined(store, entity, InventoryComponent.HOTBAR_FIRST);
                        return all != null
                                && ItemRules.takeAll(
                                        slots(all),
                                        items,
                                        lost -> errors.accept(
                                                playerRef.getUsername() + " lost " + lost.count() + " " + lost.itemId()
                                                        + " in a take that did not finish",
                                                null));
                    } catch (RuntimeException e) {
                        errors.accept("Could not take " + items + " from " + playerRef.getUsername(), e);
                        return false;
                    }
                },
                false);
    }

    @Override
    public List<ItemCost> giveAll(PlayerId player, List<ItemCost> items) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    List<ItemCost> lost = new ArrayList<>();
                    for (ItemCost item : items) {
                        try {
                            ItemContainer inventory =
                                    InventoryComponent.getCombined(store, entity, InventoryComponent.HOTBAR_FIRST);
                            ItemStack stack = new ItemStack(item.itemId(), item.count());
                            if (inventory == null
                                    || !inventory.canAddItemStack(stack)
                                    || !inventory.addItemStack(stack).succeeded()) {
                                lost.add(item);
                            }
                        } catch (RuntimeException e) {
                            errors.accept("Could not give " + item + " to " + playerRef.getUsername(), e);
                            lost.add(item);
                        }
                    }
                    return lost;
                },
                items);
    }

    @Override
    public boolean give(PlayerId player, Stored item) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    boolean adding = false;
                    try {
                        ItemStack stack = ItemStack.CODEC.decode(
                                BsonDocument.parse(item.data()), com.hypixel.hytale.codec.ExtraInfo.THREAD_LOCAL.get());
                        ItemContainer inventory =
                                InventoryComponent.getCombined(store, entity, InventoryComponent.HOTBAR_FIRST);
                        if (stack == null || !inventory.canAddItemStack(stack)) {
                            return false;
                        }
                        adding = true;
                        return inventory.addItemStack(stack).succeeded();
                    } catch (Throwable e) {
                        errors.accept(
                                (adding ? "Check whether this arrived, it counts as given: " : "Could not give ")
                                        + item.itemId() + " to " + playerRef.getUsername() + " (" + player.value()
                                        + ")",
                                e);
                        // Once the inventory was being written to, a second one is worse than an admin's look.
                        return adding;
                    }
                },
                false);
    }

    @Override
    public Optional<String> bag(PlayerId player, int slot) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    ItemContainer bag = bag(store, entity);
                    ItemStack stack = slot < 0 || slot >= bag.getCapacity() ? null : bag.getItemStack((short) slot);
                    return ItemStack.isEmpty(stack) ? Optional.<String>empty() : Optional.of(stack.getItemId());
                },
                Optional.empty());
    }

    @Override
    public Optional<Stored> takeBag(PlayerId player, int slot) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    try {
                        ItemContainer bag = bag(store, entity);
                        ItemStack stack = slot < 0 || slot >= bag.getCapacity() ? null : bag.getItemStack((short) slot);
                        if (ItemStack.isEmpty(stack)) {
                            return Optional.<Stored>empty();
                        }
                        Stored stored = new Stored(stack.getItemId(), encode(stack));
                        return bag.removeItemStackFromSlot((short) slot).succeeded()
                                ? Optional.of(stored)
                                : Optional.<Stored>empty();
                    } catch (RuntimeException e) {
                        errors.accept("Could not take an item from " + playerRef.getUsername(), e);
                        return Optional.<Stored>empty();
                    }
                },
                Optional.empty());
    }

    private static ItemRules.Ageing ageing(ItemContainer all) {
        ItemRules.Slots slots = slots(all);
        return new ItemRules.Ageing() {
            @Override
            public int size() {
                return slots.size();
            }

            @Override
            public Optional<ItemCost> at(int slot) {
                return slots.at(slot);
            }

            @Override
            public Long since(int slot) {
                return all.getItemStack((short) slot).getFromMetadataOrNull(SINCE, com.hypixel.hytale.codec.Codec.LONG);
            }

            @Override
            public void date(int slot, long day) {
                all.setItemStackForSlot(
                        (short) slot,
                        all.getItemStack((short) slot).withMetadata(SINCE, com.hypixel.hytale.codec.Codec.LONG, day));
            }

            // The whole of an item's data has no other read in Hytale 0.8.3.
            @SuppressWarnings("deprecation")
            @Override
            public void become(int slot, String itemId, int count) {
                // Other mods' data goes along without our date; durability and quality are the new item's own.
                ItemStack old = all.getItemStack((short) slot);
                all.setItemStackForSlot(
                        (short) slot,
                        new ItemStack(
                                itemId,
                                count,
                                old.withMetadata(SINCE, (org.bson.BsonValue) null)
                                        .getMetadata()));
            }
        };
    }

    private static ItemRules.Slots slots(ItemContainer all) {
        return new ItemRules.Slots() {
            @Override
            public int size() {
                return all.getCapacity();
            }

            @Override
            public Optional<ItemCost> at(int slot) {
                ItemStack stack = all.getItemStack((short) slot);
                return ItemStack.isEmpty(stack)
                        ? Optional.empty()
                        : Optional.of(new ItemCost(stack.getItemId(), stack.getQuantity()));
            }

            @Override
            public Optional<BooleanSupplier> remove(int slot, int count) {
                ItemStack stack = all.getItemStack((short) slot);
                return all.removeItemStackFromSlot((short) slot, count).succeeded()
                        ? Optional.of(() ->
                                all.addItemStack(stack.withQuantity(count)).succeeded())
                        : Optional.empty();
            }
        };
    }

    /** The player's hotbar followed by their storage, as one container: what the accessories page shows. */
    static ItemContainer bag(Store<EntityStore> store, Ref<EntityStore> entity) {
        return InventoryComponent.getCombined(store, entity, InventoryComponent.HOTBAR_FIRST);
    }

    static String encode(ItemStack stack) {
        return ItemStack.CODEC
                .encode(stack, com.hypixel.hytale.codec.ExtraInfo.THREAD_LOCAL.get())
                .asDocument()
                .toJson();
    }

    /** The item as the game knows it; throws if what was stored cannot be read. */
    static ItemStack decode(Stored item) {
        return ItemStack.CODEC.decode(
                BsonDocument.parse(item.data()), com.hypixel.hytale.codec.ExtraInfo.THREAD_LOCAL.get());
    }
}
