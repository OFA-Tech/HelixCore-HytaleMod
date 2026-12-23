package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.hud.HudManager;
import com.hypixel.hytale.server.core.ui.Anchor;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.List;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.hud.BarView;

/** What the HUDs and the hub share: reaching a player's HUD on the world thread, and drawing bars. */
final class HytaleHuds {

    private HytaleHuds() {}

    /**
     * Runs work on the world thread of an online player; does nothing for one who left.
     *
     * @param what what was being drawn, for the error message
     */
    static void onWorldThread(
            PlayerId player,
            BiConsumer<String, Throwable> errors,
            String what,
            BiConsumer<PlayerRef, HudManager> work) {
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
                errors.accept("Could not draw " + what + " of " + playerRef.getUsername(), e);
            }
        });
    }

    /**
     * Replaces the bars of a list.
     *
     * @param list the selector of the group the bars are appended to
     * @param document the bar layout, with a {@code #Name}, a {@code #Value} and a {@code #Fill}
     * @param width the width of the bar's track, as in the layout
     */
    static void bars(UICommandBuilder commands, String list, String document, int width, List<BarView> bars) {
        commands.clear(list);
        for (int index = 0; index < bars.size(); index++) {
            BarView bar = bars.get(index);
            String row = list + "[" + index + "]";
            commands.append(list, document);
            commands.set(row + " #Name.Text", bar.name());
            commands.set(row + " #Value.Text", (long) bar.value() + " / " + (long) bar.max());
            // The fill sits inside the track's 6 pixel rim, as in the layout.
            Anchor fill = new Anchor();
            fill.setLeft(Value.of(6));
            fill.setTop(Value.of(6));
            fill.setWidth(Value.of((int) Math.round((width - 12) * bar.fraction())));
            fill.setHeight(Value.of(12));
            commands.setObject(row + " #Fill.Anchor", fill);
        }
    }
}
