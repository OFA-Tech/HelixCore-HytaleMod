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
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.hud.WheelSession;
import net.ofatech.helixcore.domain.model.hud.Theme;

/**
 * Opens the skill wheel as a custom page: categories and groups as chips on the two inner rings, powers as icon
 * cells on the outer one, and the power under the mouse in a panel beside them. The cells are placed round the
 * circle by the server; all the wheel's behaviour is in {@link WheelSession}.
 */
public final class HytaleWheel {

    private static final String CELLS = "#Cells";

    private final Function<PlayerId, WheelSession> sessions;
    private final Function<PlayerId, Theme> theme;
    private final BiConsumer<PlayerId, String> trees;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param sessions makes the wheel of a player who opens it
     * @param theme the look to draw with, asked when the wheel opens
     * @param trees opens a skill tree, by id, in place of the wheel
     * @param errors receives what went wrong while opening or drawing
     */
    public HytaleWheel(
            Function<PlayerId, WheelSession> sessions,
            Function<PlayerId, Theme> theme,
            BiConsumer<PlayerId, String> trees,
            BiConsumer<String, Throwable> errors) {
        this.trees = trees;
        this.sessions = sessions;
        this.theme = theme;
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
        // Kept for the life of the page: a look changed while it is open would mix two sets of layouts.
        private final Theme look;
        private WheelSession.View shown;

        Page(PlayerRef playerRef, WheelSession session) {
            super(playerRef, CustomPageLifetime.CanDismiss, Event.CODEC);
            this.look = theme.apply(PlayerId.of(playerRef.getUuid()));
            this.session = session;
        }

        @Override
        public void build(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull UICommandBuilder commands,
                @Nonnull UIEventBuilder events,
                @Nonnull Store<EntityStore> store) {
            commands.append(look.layout("Wheel.ui"));
            for (int slot = 1; slot <= AbilitiesApi.SLOTS; slot++) {
                commands.set(
                        "#Put" + slot + ".Text",
                        Refusals.said(
                                PlayerId.of(playerRef.getUuid()),
                                Text.key("helixcore.wheel.slot_button", "Slot {slot}")
                                        .with("slot", slot)));
                click(events, "#Put" + slot, "put:" + slot);
            }
            commands.set(
                    "#Prev.Text",
                    Refusals.said(
                            PlayerId.of(playerRef.getUuid()), Text.key("helixcore.wheel.previous", "Previous page")));
            commands.set(
                    "#Next.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.wheel.next", "Next page")));
            commands.set(
                    "#NextMode.Text",
                    Refusals.said(
                            PlayerId.of(playerRef.getUuid()), Text.key("helixcore.wheel.next_mode", "Next mode")));
            commands.set(
                    "#Upgrades.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.wheel.upgrades", "Upgrades")));
            commands.set(
                    "#CancelPick.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.wheel.cancel", "Cancel")));
            commands.set(
                    "#CloseButton.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.wheel.close", "Close")));
            click(events, "#CancelPick", "cancel");
            click(events, "#Prev", "page:-1");
            click(events, "#Next", "page:1");
            click(events, "#CloseButton", "close");
            click(events, "#NextMode", "mode:");
            click(events, "#Upgrades", "tree:");
            shown = session.view();
            draw(commands, events, shown, look);
        }

        @Override
        public void handleDataEvent(
                @Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Event event) {
            try {
                if (event.action == null || event.action.equals("close")) {
                    close();
                    return;
                }
                if (event.action.equals("tree:")) {
                    if (shown != null && !shown.detail().tree().isEmpty()) {
                        // Opening the tree replaces the wheel.
                        trees.accept(
                                PlayerId.of(playerRef.getUuid()), shown.detail().tree());
                    }
                    return;
                }
                // The mode button is bound once, so it names no ability: it means the one being shown.
                String action = event.action.equals("mode:") && shown != null
                        ? "mode:" + shown.detail().id()
                        : event.action;
                WheelSession.View next = session.act(action);
                if (next.close()) {
                    close();
                } else if (!next.equals(shown)) {
                    // Hovering a cell that is already shown changes nothing, and redrawing it under the mouse
                    // would report the hover again.
                    shown = next;
                    UICommandBuilder commands = new UICommandBuilder();
                    UIEventBuilder events = new UIEventBuilder();
                    draw(commands, events, next, look);
                    sendUpdate(commands, events, false);
                }
            } catch (Throwable e) {
                errors.accept("The skill wheel of " + playerRef.getUsername() + " failed on " + event.action, e);
                close();
            }
        }

        private void draw(UICommandBuilder commands, UIEventBuilder events, WheelSession.View view, Theme look) {
            WheelSession.Detail detail = view.detail();
            commands.set(
                    "#DetailTitle.Text",
                    detail.title().isEmpty()
                            ? Refusals.said(
                                    PlayerId.of(playerRef.getUuid()), Text.key("helixcore.wheel.title", "Skill wheel"))
                            : detail.title());
            commands.set("#DetailKind.Text", detail.kind());
            commands.set("#DetailHow.Text", detail.how());
            commands.set("#DetailCost.Text", detail.cost());
            commands.set("#DetailState.Text", detail.state());
            commands.set("#DetailSlot.Text", detail.slot());
            commands.set("#DetailMastery.Text", detail.mastery());
            commands.set(
                    "#DetailMode.Text",
                    detail.mode().isEmpty()
                            ? ""
                            : Refusals.said(
                                    PlayerId.of(playerRef.getUuid()),
                                    Text.key("helixcore.wheel.mode_line", "Mode: {mode}")
                                            .with("mode", detail.mode())));
            commands.set("#NextMode.Visible", !detail.mode().isEmpty());
            commands.set("#DetailAbout.Text", detail.about());
            commands.set("#Upgrades.Visible", !detail.tree().isEmpty());
            commands.set("#Info.Text", view.info());
            commands.set("#Picker.Visible", view.picking());
            commands.set("#Prev.Visible", view.pages() > 1);
            commands.set("#Next.Visible", view.pages() > 1);
            commands.clear(CELLS);
            for (int index = 0; index < view.cells().size(); index++) {
                WheelSession.Cell cell = view.cells().get(index);
                String row = CELLS + "[" + index + "]";
                String button = row + " #Button";
                commands.append(CELLS, look.layout(cell.ring() >= 2 ? "WheelCell.ui" : "WheelChip.ui"));
                Anchor anchor = new Anchor();
                anchor.setLeft(Value.of(cell.x()));
                anchor.setTop(Value.of(cell.y()));
                anchor.setWidth(Value.of(cell.width()));
                anchor.setHeight(Value.of(cell.height()));
                commands.setObject(row + ".Anchor", anchor);
                if (cell.ring() >= 2) {
                    String icon = HytaleIcons.path(cell.icon(), 32);
                    commands.set(row + " #Icon.Visible", !icon.isEmpty());
                    if (!icon.isEmpty()) {
                        commands.set(row + " #Icon.Background", icon);
                    }
                    commands.set(row + " #Label.Text", icon.isEmpty() ? cell.label() : "");
                    commands.set(row + " #BadgeBox.Visible", !cell.badge().isEmpty());
                    commands.set(row + " #Badge.Text", cell.badge());
                } else {
                    commands.set(button + ".Text", cell.label());
                    commands.set(button + ".Disabled", cell.chosen());
                }
                click(events, button, cell.action());
                if (!cell.hover().isEmpty()) {
                    events.addEventBinding(
                            CustomUIEventBindingType.MouseEntered,
                            button,
                            EventData.of(Event.ACTION, cell.hover()),
                            false);
                }
                if (!cell.assign().isEmpty()) {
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
