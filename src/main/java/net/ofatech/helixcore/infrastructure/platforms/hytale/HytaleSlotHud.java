package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.hud.BarView;
import net.ofatech.helixcore.domain.model.hud.SlotView;
import net.ofatech.helixcore.domain.model.hud.Theme;
import net.ofatech.helixcore.domain.ports.SlotHud;

/**
 * Draws the combat HUD, bottom right: the player's energy bars over six ability slots. A slot is lit while its
 * ability is ready or switched on, and the state is also written in it.
 */
public final class HytaleSlotHud implements SlotHud {

    private static final String KEY = "HelixCore_Slots";
    private static final String SLOTS = "#Slots";
    private static final String DRAWN = "the ability slots";

    private final Function<PlayerId, Theme> theme;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param theme each player's look, asked on every redraw
     * @param errors receives what went wrong while drawing, so a HUD problem never breaks an ability
     */
    public HytaleSlotHud(Function<PlayerId, Theme> theme, BiConsumer<String, Throwable> errors) {
        this.theme = theme;
        this.errors = errors;
    }

    @Override
    public void show(PlayerId player, List<SlotView> slots, List<BarView> bars) {
        HytaleHuds.onWorldThread(player, errors, DRAWN, (playerRef, hud) -> {
            Theme look = theme.apply(player);
            SlotsHud existing = hud.getCustomHud(KEY) instanceof SlotsHud shown ? shown : null;
            if (existing != null && existing.look.equals(look)) {
                existing.slots = slots;
                existing.bars = bars;
                UICommandBuilder commands = new UICommandBuilder();
                fill(player, commands, slots, bars, look);
                existing.update(false, commands);
                return;
            }
            // Layouts are only appended when a HUD is built, so another look needs a new one.
            if (existing != null) {
                hud.removeCustomHud(playerRef, KEY);
            }
            hud.addCustomHud(playerRef, new SlotsHud(playerRef, look, slots, bars));
        });
    }

    /** Builds a showing HUD again if the player's look is no longer the one it was built with. */
    public void restyle(PlayerId player) {
        HytaleHuds.onWorldThread(player, errors, DRAWN, (playerRef, hud) -> {
            Theme look = theme.apply(player);
            if (hud.getCustomHud(KEY) instanceof SlotsHud shown && !shown.look.equals(look)) {
                hud.removeCustomHud(playerRef, KEY);
                hud.addCustomHud(playerRef, new SlotsHud(playerRef, look, shown.slots, shown.bars));
            }
        });
    }

    @Override
    public void hide(PlayerId player) {
        HytaleHuds.onWorldThread(player, errors, DRAWN, (playerRef, hud) -> hud.removeCustomHud(playerRef, KEY));
    }

    private static void fill(
            PlayerId reader, UICommandBuilder commands, List<SlotView> slots, List<BarView> bars, Theme theme) {
        HytaleHuds.bars(commands, "#Bars", theme.layout("HudBar.ui"), 240, bars);
        commands.clear(SLOTS);
        for (int index = 0; index < slots.size(); index++) {
            SlotView slot = slots.get(index);
            String cell = SLOTS + "[" + index + "]";
            boolean lit = slot.state() == SlotView.State.READY
                    || slot.state() == SlotView.State.ON
                    || slot.state() == SlotView.State.CHARGING;
            commands.append(SLOTS, theme.layout("SlotCell.ui"));
            commands.set(cell + " #On.Visible", lit);
            commands.set(cell + " #Off.Visible", !lit);
            commands.set(cell + " #Key.Text", slot.key());
            String icon = HytaleIcons.path(slot.icon(), 16);
            commands.set(cell + " #Icon.Visible", !icon.isEmpty());
            if (!icon.isEmpty()) {
                commands.set(cell + " #Icon.Background", icon);
            }
            commands.set(cell + " #Label.Text", icon.isEmpty() ? slot.name() : "");
            commands.set(cell + " #Name.Text", under(reader, slot));
        }
    }

    // Under the slot: what the ability is doing, or its name while it is simply ready.
    private static String under(PlayerId reader, SlotView slot) {
        return switch (slot.state()) {
            case EMPTY -> Refusals.said(reader, Text.key("helixcore.slots.empty", "Empty"));
            case READY -> slot.name();
            case ON -> Refusals.said(reader, Text.key("helixcore.wheel.on", "ON"));
            case COOLDOWN -> slot.secondsLeft() + "s";
            case CHARGING ->
                Refusals.said(
                        reader,
                        Text.key("helixcore.slots.charge", "Charge {seconds}s").with("seconds", slot.secondsLeft()));
            case LOCKED, MISSING -> Refusals.said(reader, Text.key("helixcore.slots.locked", "Locked"));
        };
    }

    private final class SlotsHud extends CustomUIHud {

        private volatile List<SlotView> slots;
        private volatile List<BarView> bars;
        private final Theme look;

        SlotsHud(PlayerRef playerRef, Theme look, List<SlotView> slots, List<BarView> bars) {
            super(playerRef, KEY, 40);
            this.look = look;
            this.slots = slots;
            this.bars = bars;
        }

        @Override
        protected void build(UICommandBuilder commands) {
            commands.append(look.layout("SlotHud.ui"));
            fill(PlayerId.of(getPlayerRef().getUuid()), commands, slots, bars, look);
        }
    }
}
