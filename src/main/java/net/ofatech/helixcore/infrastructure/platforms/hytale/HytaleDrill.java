package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.hud.DrillSession;
import net.ofatech.helixcore.domain.model.hud.Theme;

/**
 * Shows a training drill as a custom page and keeps it moving. The rules are all in {@link DrillSession}; this
 * class draws what it says and sends it the buttons. A strike is judged by where the marker is when the click
 * reaches the server, so the marker a player sees is behind by their ping; the good cells around the target
 * are there to forgive that.
 */
public final class HytaleDrill {

    private static final String TRACK = "#Track";

    private final Function<PlayerId, Theme> theme;
    private final BiConsumer<String, Throwable> errors;
    private final Map<UUID, Page> open = new ConcurrentHashMap<>();

    public HytaleDrill(Function<PlayerId, Theme> theme, BiConsumer<String, Throwable> errors) {
        this.theme = theme;
        this.errors = errors;
    }

    public void open(PlayerId player, DrillSession session) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> entity = playerRef == null ? null : playerRef.getReference();
        if (entity == null || !entity.isValid()) {
            return;
        }
        Store<EntityStore> store = entity.getStore();
        World world = store.getExternalData().getWorld();
        world.execute(() -> {
            try {
                Player component = entity.isValid() ? store.getComponent(entity, Player.getComponentType()) : null;
                if (component != null) {
                    Page page = new Page(playerRef, session, world);
                    component.getPageManager().openCustomPage(entity, store, page);
                    open.put(player.value(), page);
                }
            } catch (RuntimeException e) {
                errors.accept("Could not open a drill for " + playerRef.getUsername(), e);
            }
        });
    }

    /** Moves every open drill on; call it several times a second. Costs nothing while no drill is open. */
    public void tick() {
        open.values().forEach(page -> page.world.execute(page::refresh));
    }

    /** Drops the page of a player who left. */
    public void forget(PlayerId player) {
        open.remove(player.value());
    }

    private final class Page extends InteractiveCustomUIPage<HytaleHub.Event> {

        private final DrillSession session;
        private final World world;
        private final Theme look;
        // What the player's screen shows now, so that only what changed is sent.
        private DrillSession.View shown;

        Page(PlayerRef playerRef, DrillSession session, World world) {
            super(playerRef, CustomPageLifetime.CanDismiss, HytaleHub.Event.CODEC);
            this.look = theme.apply(PlayerId.of(playerRef.getUuid()));
            this.session = session;
            this.world = world;
        }

        @Override
        public void build(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull UICommandBuilder commands,
                @Nonnull UIEventBuilder events,
                @Nonnull Store<EntityStore> store) {
            commands.append(look.layout("Drill.ui"));
            commands.set(
                    "#Strike.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.drill.strike", "Strike")));
            commands.set(
                    "#Again.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.drill.again", "Train again")));
            commands.set(
                    "#Close.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.drill.leave", "Leave")));
            for (int cell = 0; cell < DrillSession.TRACK; cell++) {
                commands.append(TRACK, look.layout("DrillCell.ui"));
            }
            click(events, "#Strike", DrillSession.STRIKE);
            for (int key = 0; key < DrillSession.KEYS; key++) {
                click(events, "#Key" + key, DrillSession.KEY + key);
            }
            click(events, "#Again", DrillSession.AGAIN);
            click(events, "#Close", "close");
            shown = null;
            draw(commands, session.view());
        }

        @Override
        public void handleDataEvent(
                @Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull HytaleHub.Event event) {
            try {
                String action = event.action();
                if (action == null || action.equals("close")) {
                    open.remove(playerRef.getUuid(), this);
                    close();
                    return;
                }
                send(session.act(action));
            } catch (RuntimeException e) {
                errors.accept("The drill of " + playerRef.getUsername() + " failed", e);
                open.remove(playerRef.getUuid(), this);
                close();
            }
        }

        @Override
        public void onDismiss(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store) {
            open.remove(playerRef.getUuid(), this);
            super.onDismiss(ref, store);
        }

        // On the world thread, from the tick.
        private void refresh() {
            if (open.get(playerRef.getUuid()) != this) {
                return;
            }
            try {
                session.tick();
                send(session.view());
            } catch (RuntimeException e) {
                errors.accept("The drill of " + playerRef.getUsername() + " failed", e);
                open.remove(playerRef.getUuid(), this);
            }
        }

        private void send(DrillSession.View view) {
            if (view.equals(shown)) {
                return;
            }
            UICommandBuilder commands = new UICommandBuilder();
            draw(commands, view);
            sendUpdate(commands, false);
        }

        private void draw(UICommandBuilder commands, DrillSession.View view) {
            DrillSession.View before = shown;
            shown = view;
            if (before == null || !before.title().equals(view.title())) {
                commands.set("#Title.Text", view.title());
            }
            if (before == null || !before.status().equals(view.status())) {
                commands.set("#Status.Text", view.status());
            }
            if (before == null || !before.result().equals(view.result())) {
                commands.set("#Result.Text", view.result());
            }
            if (before == null || before.over() != view.over() || before.sequence() != view.sequence()) {
                commands.set("#Strike.Visible", !view.over() && !view.sequence());
                commands.set("#Keys.Visible", !view.over() && view.sequence());
                commands.set("#Again.Visible", view.over());
            }
            if (before == null || before.timeLeft() != view.timeLeft() || before.timeTotal() != view.timeTotal()) {
                // The clock of a sequence: redrawn once a second, when its whole seconds change.
                HytaleHuds.bars(
                        commands,
                        "#Time",
                        look.layout("HudBar.ui"),
                        240,
                        view.timeTotal() == 0
                                ? java.util.List.of()
                                : java.util.List.of(new net.ofatech.helixcore.domain.model.hud.BarView(
                                        "Time", view.timeLeft(), view.timeTotal())));
            }
            for (int index = 0; index < view.track().size(); index++) {
                DrillSession.Cell cell = view.track().get(index);
                if (before != null && before.track().get(index).equals(cell)) {
                    continue;
                }
                String at = TRACK + "[" + index + "] ";
                commands.set(at + "#Marker.Visible", cell.marker());
                commands.set(at + "#Box.Visible", cell.mark() != DrillSession.Mark.NONE);
                commands.set(at + "#Good.Visible", cell.mark() == DrillSession.Mark.GOOD);
                commands.set(at + "#Perfect.Visible", cell.mark() == DrillSession.Mark.PERFECT);
                commands.set(at + "#Glyph.Text", cell.glyph());
            }
        }

        private static void click(UIEventBuilder events, String selector, String action) {
            events.addEventBinding(
                    CustomUIEventBindingType.Activating, selector, EventData.of(HytaleHub.Event.ACTION, action));
        }
    }
}
