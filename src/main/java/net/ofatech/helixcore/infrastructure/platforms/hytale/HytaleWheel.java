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
import com.hypixel.hytale.server.core.ui.Anchor;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.application.hud.WheelSession;

/**
 * Opens the skill wheel as a custom page. The rings are plain buttons placed around a circle by the server; all
 * the wheel's behaviour is in {@link WheelSession}.
 */
public final class HytaleWheel {

    private static final String LAYOUT = "Pages/HelixCore/Wheel.ui";
    private static final String CELL = "Pages/HelixCore/WheelCell.ui";
    private static final String CELLS = "#Cells";

    private final Function<PlayerId, WheelSession> sessions;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param sessions makes the wheel of a player who opens it
     * @param errors receives what went wrong while opening or drawing
     */
    public HytaleWheel(Function<PlayerId, WheelSession> sessions, BiConsumer<String, Throwable> errors) {
        this.sessions = sessions;
        this.errors = errors;
    }

    public void open(PlayerId player) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> entity = playerRef == null ? null : playerRef.getReference();
        if (entity == null || !entity.isValid()) {
            return;
        }
        Store<EntityStore> store = entity.getStore();
        store.getExternalData().getWorld().execute(() -> {
            try {
                Player component = entity.isValid() ? store.getComponent(entity, Player.getComponentType()) : null;
                if (component != null) {
                    component
                            .getPageManager()
                            .openCustomPage(entity, store, new Page(playerRef, sessions.apply(player)));
                }
            } catch (RuntimeException e) {
                errors.accept("Could not open the skill wheel of " + playerRef.getUsername(), e);
            }
        });
    }

    private final class Page extends InteractiveCustomUIPage<Event> {

        private final WheelSession session;
        private WheelSession.View shown;

        Page(PlayerRef playerRef, WheelSession session) {
            super(playerRef, CustomPageLifetime.CanDismiss, Event.CODEC);
            this.session = session;
        }

        @Override
        public void build(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull UICommandBuilder commands,
                @Nonnull UIEventBuilder events,
                @Nonnull Store<EntityStore> store) {
            commands.append(LAYOUT);
            for (int slot = 1; slot <= AbilitiesApi.SLOTS; slot++) {
                click(events, "#Put" + slot, "put:" + slot);
            }
            click(events, "#CancelPick", "cancel");
            click(events, "#Prev", "page:-1");
            click(events, "#Next", "page:1");
            click(events, "#CloseButton", "close");
            shown = session.view();
            draw(commands, events, shown);
        }

        @Override
        public void handleDataEvent(
                @Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Event event) {
            try {
                if (event.action == null || event.action.equals("close")) {
                    close();
                    return;
                }
                WheelSession.View next = session.act(event.action);
                if (next.close()) {
                    close();
                } else if (!next.equals(shown)) {
                    // Hovering a cell that is already chosen changes nothing, and redrawing it under the mouse
                    // would report the hover again.
                    shown = next;
                    UICommandBuilder commands = new UICommandBuilder();
                    UIEventBuilder events = new UIEventBuilder();
                    draw(commands, events, next);
                    sendUpdate(commands, events, false);
                }
            } catch (RuntimeException e) {
                errors.accept("The skill wheel of " + playerRef.getUsername() + " failed on " + event.action, e);
                close();
            }
        }

        private static void draw(UICommandBuilder commands, UIEventBuilder events, WheelSession.View view) {
            commands.set("#Info.Text", view.info());
            commands.set("#Picker.Visible", view.picking());
            commands.set("#Prev.Visible", view.pages() > 1);
            commands.set("#Next.Visible", view.pages() > 1);
            commands.clear(CELLS);
            for (int index = 0; index < view.cells().size(); index++) {
                WheelSession.Cell cell = view.cells().get(index);
                String row = CELLS + "[" + index + "]";
                String button = row + " #Button";
                commands.append(CELLS, CELL);
                Anchor anchor = new Anchor();
                anchor.setLeft(Value.of(cell.x()));
                anchor.setTop(Value.of(cell.y()));
                anchor.setWidth(Value.of(cell.width()));
                anchor.setHeight(Value.of(cell.height()));
                commands.setObject(row + ".Anchor", anchor);
                commands.set(button + ".Text", cell.chosen() ? "[ " + cell.label() + " ]" : cell.label());
                click(events, button, cell.action());
                if (cell.assign().isEmpty()) {
                    // The two inner rings also open on hover, as the wheel in SupernaturalBloodlines does.
                    events.addEventBinding(
                            CustomUIEventBindingType.MouseEntered, button, EventData.of(Event.ACTION, cell.action()));
                } else {
                    events.addEventBinding(
                            CustomUIEventBindingType.RightClicking, button, EventData.of(Event.ACTION, cell.assign()));
                }
            }
        }

        private static void click(UIEventBuilder events, String selector, String action) {
            events.addEventBinding(CustomUIEventBindingType.Activating, selector, EventData.of(Event.ACTION, action));
        }
    }

    /** What a click or hover sends back: the action of the cell. */
    public static final class Event {

        static final String ACTION = "Action";
        static final BuilderCodec<Event> CODEC = BuilderCodec.builder(Event.class, Event::new)
                .append(new KeyedCodec<>(ACTION, Codec.STRING), (event, value) -> event.action = value, e -> e.action)
                .add()
                .build();

        private String action;
    }
}
