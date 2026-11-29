package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud;
import com.hypixel.hytale.server.core.entity.entities.player.hud.HudManager;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.List;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.hud.SlotView;
import net.ofatech.helixcore.domain.ports.SlotHud;

/** Draws the ability slots as a custom HUD: one text cell per slot, bottom right. */
public final class HytaleSlotHud implements SlotHud {

    private static final String KEY = "HelixCore_Slots";
    private static final String LAYOUT = "Pages/HelixCore/SlotHud.ui";
    private static final String CELL = "Pages/HelixCore/SlotCell.ui";
    private static final String SLOTS = "#Slots";

    private final BiConsumer<String, Throwable> errors;

    /**
     * @param errors receives what went wrong while drawing, so a HUD problem never breaks an ability
     */
    public HytaleSlotHud(BiConsumer<String, Throwable> errors) {
        this.errors = errors;
    }

    @Override
    public void show(PlayerId player, List<SlotView> slots, String status) {
        onWorldThread(player, (playerRef, hud) -> {
            if (hud.getCustomHud(KEY) instanceof SlotsHud existing) {
                existing.slots = slots;
                existing.status = status;
                UICommandBuilder commands = new UICommandBuilder();
                fill(commands, slots, status);
                existing.update(false, commands);
            } else {
                hud.addCustomHud(playerRef, new SlotsHud(playerRef, slots, status));
            }
        });
    }

    @Override
    public void hide(PlayerId player) {
        onWorldThread(player, (playerRef, hud) -> hud.removeCustomHud(playerRef, KEY));
    }

    private static void fill(UICommandBuilder commands, List<SlotView> slots, String status) {
        commands.set("#Status.Text", status);
        commands.clear(SLOTS);
        for (int index = 0; index < slots.size(); index++) {
            SlotView slot = slots.get(index);
            String cell = SLOTS + "[" + index + "]";
            commands.append(SLOTS, CELL);
            commands.set(cell + " #Key.Text", slot.key());
            commands.set(cell + " #Name.Text", slot.state() == SlotView.State.EMPTY ? "Empty" : slot.name());
            commands.set(cell + " #State.Text", state(slot));
        }
    }

    private static String state(SlotView slot) {
        String mastery = slot.mastery() > 0 ? " | " + slot.mastery() : "";
        return switch (slot.state()) {
            case EMPTY -> "";
            case READY -> "Ready" + mastery;
            case ON -> "ON" + mastery;
            case COOLDOWN -> slot.secondsLeft() + "s" + mastery;
            case MISSING -> "Unavailable";
        };
    }

    private void onWorldThread(PlayerId player, BiConsumer<PlayerRef, HudManager> work) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> entity = playerRef == null ? null : playerRef.getReference();
        if (entity == null || !entity.isValid()) {
            return;
        }
        Store<EntityStore> store = entity.getStore();
        store.getExternalData().getWorld().execute(() -> {
            try {
                if (!entity.isValid()) {
                    return;
                }
                Player component = store.getComponent(entity, Player.getComponentType());
                if (component != null) {
                    work.accept(playerRef, component.getHudManager());
                }
            } catch (RuntimeException e) {
                errors.accept("Could not draw the ability slots of " + playerRef.getUsername(), e);
            }
        });
    }

    private static final class SlotsHud extends CustomUIHud {

        private volatile List<SlotView> slots;
        private volatile String status;

        SlotsHud(PlayerRef playerRef, List<SlotView> slots, String status) {
            super(playerRef, KEY, 40);
            this.slots = slots;
            this.status = status;
        }

        @Override
        protected void build(UICommandBuilder commands) {
            commands.append(LAYOUT);
            fill(commands, slots, status);
        }
    }
}
