package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.ui.ItemGridSlot;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.item.EquipmentService;
import net.ofatech.helixcore.domain.model.hud.Theme;
import net.ofatech.helixcore.domain.model.item.AccessorySlot;

/**
 * The accessories page: the player's accessory slots above their own items, both as real item slots. Dragging an
 * item onto an accessory slot puts it on, dragging it back takes it off, and a double click does either. Item grids
 * in custom pages, and the events they send, follow CORE - Custom Inventory (CC0).
 */
public final class HytaleAccessories {

    private static final String ACCESSORIES = "#AccessoryGrid";
    private static final String BAG = "#BagGrid";
    // Must match InventorySectionId in the layout: how a drop says which grid the item came from.
    private static final int ACCESSORY_SECTION = -1071;
    private static final int BAG_SECTION = -1072;

    private final EquipmentService equipment;
    private final Function<PlayerId, Theme> theme;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param equipment the accessory rules and storage
     * @param errors receives what went wrong while opening or moving
     */
    public HytaleAccessories(
            EquipmentService equipment, Function<PlayerId, Theme> theme, BiConsumer<String, Throwable> errors) {
        this.theme = theme;
        this.equipment = equipment;
        this.errors = errors;
    }

    /**
     * @param player whose accessories to open
     */
    public void open(PlayerId player) {
        HytalePlayers.tell(player, (playerRef, entity, store, world) -> {
            try {
                Player component = store.getComponent(entity, Player.getComponentType());
                if (component != null) {
                    component.getPageManager().openCustomPage(entity, store, new Page(playerRef, player));
                }
            } catch (RuntimeException e) {
                errors.accept("Could not open the accessories of " + playerRef.getUsername(), e);
            }
            return null;
        });
    }

    /**
     * @param slots the kinds of accessory slot
     * @return the key of every slot, in the order the page shows them
     */
    public static List<String> keys(List<AccessorySlot> slots) {
        List<String> keys = new ArrayList<>();
        for (AccessorySlot slot : slots) {
            for (int index = 0; index < slot.count(); index++) {
                keys.add(slot.key(index));
            }
        }
        return keys;
    }

    private final class Page extends InteractiveCustomUIPage<Event> {

        private final PlayerId player;
        private final Theme look;

        Page(PlayerRef playerRef, PlayerId player) {
            super(playerRef, CustomPageLifetime.CanDismiss, Event.CODEC);
            this.look = theme.apply(PlayerId.of(playerRef.getUuid()));
            this.player = player;
        }

        @Override
        public void build(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull UICommandBuilder commands,
                @Nonnull UIEventBuilder events,
                @Nonnull Store<EntityStore> store) {
            commands.append(look.layout("Accessories.ui"));
            for (String grid : List.of(ACCESSORIES, BAG)) {
                events.addEventBinding(
                        CustomUIEventBindingType.Dropped, grid, new EventData().append(Event.GRID, grid), false);
                events.addEventBinding(
                        CustomUIEventBindingType.SlotDoubleClicking,
                        grid,
                        new EventData().append(Event.GRID, grid).append(Event.DOUBLE, "yes"),
                        false);
            }
            commands.set(
                    "#Heading.Text", Refusals.said(player, Text.key("helixcore.accessories.title", "Accessories")));
            commands.set("#Yours.Text", Refusals.said(player, Text.key("helixcore.accessories.yours", "Your items")));
            draw(commands, ref, store, help());
        }

        @Override
        public void handleDataEvent(
                @Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Event event) {
            try {
                if (event.grid == null || event.slotIndex == null) {
                    close();
                    return;
                }
                Result<String> moved = move(event);
                UICommandBuilder commands = new UICommandBuilder();
                // Drawn again whatever happened, so the slots always show where the items really are.
                draw(
                        commands,
                        ref,
                        store,
                        moved == null || moved.isSuccess() ? help() : Refusals.said(player, moved.error()));
                sendUpdate(commands, new UIEventBuilder(), false);
            } catch (RuntimeException e) {
                errors.accept("The accessories of " + playerRef.getUsername() + " failed", e);
                close();
            }
        }

        // Null when the event moves nothing, such as an item dropped back on its own grid.
        private Result<String> move(Event event) {
            List<AccessorySlot> slots = equipment.slots();
            List<String> keys = keys(slots);
            boolean onAccessories = event.grid.equals(ACCESSORIES);
            int target = event.slotIndex;
            if (event.doubleClick != null) {
                if (!onAccessories) {
                    return equipment.equipFromBag(player, target);
                }
                return target >= 0 && target < keys.size() ? equipment.unequip(player, keys.get(target)) : null;
            }
            Integer fromSection = event.dragSourceSection != null ? event.dragSourceSection : event.sourceSection;
            Integer fromSlot = event.dragSourceSlot != null ? event.dragSourceSlot : event.sourceSlot;
            if (fromSection == null || fromSlot == null) {
                return null;
            }
            if (onAccessories && fromSection == BAG_SECTION && target >= 0 && target < keys.size()) {
                String key = keys.get(target);
                int split = key.lastIndexOf('#');
                return equipment.equipFromBag(
                        player, fromSlot, key.substring(0, split), Integer.parseInt(key.substring(split + 1)));
            }
            if (!onAccessories && fromSection == ACCESSORY_SECTION && fromSlot >= 0 && fromSlot < keys.size()) {
                return equipment.unequip(player, keys.get(fromSlot));
            }
            return null;
        }

        private String help() {
            return Refusals.said(
                    player,
                    Text.key(
                            "helixcore.screen.accessory_help",
                            "Drag an item onto a slot to put it on, or double-click it."));
        }

        private void draw(UICommandBuilder commands, Ref<EntityStore> ref, Store<EntityStore> store, String info) {
            List<AccessorySlot> slots = equipment.slots();
            List<String> names = new ArrayList<>();
            for (AccessorySlot slot : slots) {
                for (int index = 0; index < slot.count(); index++) {
                    names.add(slot.count() == 1 ? slot.name() : slot.name() + " " + (index + 1));
                }
            }
            int waiting = equipment.waiting(player).size();
            String kept = waiting == 0
                    ? ""
                    : " "
                            + Refusals.said(
                                    player,
                                    Text.key(
                                                    "helixcore.screen.waiting_room",
                                                    "Waiting for room in your inventory: {number}.")
                                            .with("number", waiting));
            commands.set(
                    "#Info.Text",
                    (slots.isEmpty()
                                    ? Refusals.said(
                                            player,
                                            Text.key(
                                                    "helixcore.screen.no_accessory_slots",
                                                    "This server has no accessory slots."))
                                    : info)
                            + kept);
            commands.set("#Names.Text", String.join("  |  ", names));

            List<String> keys = keys(slots);
            ItemGridSlot[] accessories = new ItemGridSlot[keys.size()];
            for (int index = 0; index < accessories.length; index++) {
                accessories[index] = slot(equipment
                        .stored(player, keys.get(index))
                        .map(HytaleItems::decode)
                        .orElse(null));
            }
            commands.set(ACCESSORIES + ".Slots", accessories);

            ItemContainer bag = HytaleItems.bag(store, ref);
            ItemGridSlot[] items = new ItemGridSlot[bag.getCapacity()];
            for (short index = 0; index < items.length; index++) {
                items[index] = slot(bag.getItemStack(index));
            }
            commands.set(BAG + ".Slots", items);
        }

        private static ItemGridSlot slot(ItemStack stack) {
            ItemGridSlot slot = ItemStack.isEmpty(stack) ? new ItemGridSlot() : new ItemGridSlot(stack);
            slot.setActivatable(true);
            return slot;
        }
    }

    /** What a grid sends back: which grid, the slot under the mouse, and where a dragged item came from. */
    public static final class Event {

        static final String GRID = "Grid";
        static final String DOUBLE = "Double";
        static final BuilderCodec<Event> CODEC = BuilderCodec.builder(Event.class, Event::new)
                .append(new KeyedCodec<>(GRID, Codec.STRING), (event, value) -> event.grid = value, e -> e.grid)
                .add()
                .append(
                        new KeyedCodec<>(DOUBLE, Codec.STRING),
                        (event, value) -> event.doubleClick = value,
                        e -> e.doubleClick)
                .add()
                .append(
                        new KeyedCodec<>("SlotIndex", Codec.INTEGER),
                        (event, value) -> event.slotIndex = value,
                        e -> e.slotIndex)
                .add()
                .append(
                        new KeyedCodec<>("SourceInventorySectionId", Codec.INTEGER),
                        (event, value) -> event.sourceSection = value,
                        e -> e.sourceSection)
                .add()
                .append(
                        new KeyedCodec<>("SourceSlotId", Codec.INTEGER),
                        (event, value) -> event.sourceSlot = value,
                        e -> e.sourceSlot)
                .add()
                .append(
                        new KeyedCodec<>("DragSourceInventorySectionId", Codec.INTEGER),
                        (event, value) -> event.dragSourceSection = value,
                        e -> e.dragSourceSection)
                .add()
                .append(
                        new KeyedCodec<>("DragSourceSlotId", Codec.INTEGER),
                        (event, value) -> event.dragSourceSlot = value,
                        e -> e.dragSourceSlot)
                .add()
                .build();

        private String grid;
        private String doubleClick;
        private Integer slotIndex;
        private Integer sourceSection;
        private Integer sourceSlot;
        private Integer dragSourceSection;
        private Integer dragSourceSlot;
    }
}
