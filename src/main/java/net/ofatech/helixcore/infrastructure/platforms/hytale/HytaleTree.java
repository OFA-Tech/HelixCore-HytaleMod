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
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.hud.TreeSession;
import net.ofatech.helixcore.domain.model.hud.Theme;

/**
 * Opens a skill tree as a custom page: a window onto the map of its nodes, with the lines between them, and a
 * panel for the chosen node. Where everything goes and what a click does is all in {@link TreeSession}.
 */
public final class HytaleTree {

    private static final String LINES = "#Lines";
    private static final String NODES = "#Nodes";

    private final BiFunction<PlayerId, String, Optional<TreeSession>> sessions;
    private final Function<PlayerId, Theme> theme;
    private final Consumer<PlayerId> back;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param sessions makes a player's view of a tree, by the tree's id; empty if there is no such tree
     * @param theme the look to draw with, asked when the page opens
     * @param back opens the page the tree was opened from
     * @param errors receives what went wrong while opening or drawing
     */
    public HytaleTree(
            BiFunction<PlayerId, String, Optional<TreeSession>> sessions,
            Function<PlayerId, Theme> theme,
            Consumer<PlayerId> back,
            BiConsumer<String, Throwable> errors) {
        this.sessions = sessions;
        this.theme = theme;
        this.back = back;
        this.errors = errors;
    }

    public void open(PlayerId player, String treeId) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> entity = playerRef == null ? null : playerRef.getReference();
        Optional<TreeSession> session = sessions.apply(player, treeId);
        if (entity == null || !entity.isValid() || session.isEmpty()) {
            return;
        }
        Store<EntityStore> store = entity.getStore();
        store.getExternalData().getWorld().execute(() -> {
            try {
                Player component = entity.isValid() ? store.getComponent(entity, Player.getComponentType()) : null;
                if (component != null) {
                    component
                            .getPageManager()
                            .openCustomPage(entity, store, new Page(playerRef, player, session.get()));
                }
            } catch (RuntimeException e) {
                errors.accept("Could not open the skill tree " + treeId + " of " + playerRef.getUsername(), e);
            }
        });
    }

    private final class Page extends InteractiveCustomUIPage<Event> {

        private final PlayerId player;
        private final TreeSession session;
        // Kept for the life of the page: a look changed while it is open would mix two sets of layouts.
        private final Theme look;

        Page(PlayerRef playerRef, PlayerId player, TreeSession session) {
            super(playerRef, CustomPageLifetime.CanDismiss, Event.CODEC);
            this.look = theme.apply(PlayerId.of(playerRef.getUuid()));
            this.player = player;
            this.session = session;
        }

        @Override
        public void build(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull UICommandBuilder commands,
                @Nonnull UIEventBuilder events,
                @Nonnull Store<EntityStore> store) {
            commands.append(look.layout("Tree.ui"));
            commands.set(
                    "#PanLeft.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.tree.left", "Left")));
            commands.set(
                    "#PanUp.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.tree.up", "Up")));
            commands.set(
                    "#PanDown.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.tree.down", "Down")));
            commands.set(
                    "#PanRight.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.tree.right", "Right")));
            commands.set(
                    "#Back.Text",
                    Refusals.said(PlayerId.of(playerRef.getUuid()), Text.key("helixcore.tree.back", "Back")));
            click(events, "#PanLeft", "pan|-1|0");
            click(events, "#PanRight", "pan|1|0");
            click(events, "#PanUp", "pan|0|-1");
            click(events, "#PanDown", "pan|0|1");
            click(events, "#Buy", "buy");
            click(events, "#Back", "back");
            draw(commands, events, session.view(), look);
        }

        @Override
        public void handleDataEvent(
                @Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Event event) {
            try {
                if (event.action == null || event.action.equals("close")) {
                    close();
                    return;
                }
                if (event.action.equals("back")) {
                    // Opening the other page replaces this one.
                    back.accept(player);
                    return;
                }
                UICommandBuilder commands = new UICommandBuilder();
                UIEventBuilder events = new UIEventBuilder();
                draw(commands, events, session.act(event.action), look);
                sendUpdate(commands, events, false);
            } catch (RuntimeException e) {
                errors.accept("The skill tree of " + playerRef.getUsername() + " failed on " + event.action, e);
                close();
            }
        }

        private void draw(UICommandBuilder commands, UIEventBuilder events, TreeSession.View view, Theme look) {
            commands.set("#Title.Text", view.title());
            commands.set("#Progress.Text", view.progress());
            commands.set(
                    "#Points.Text",
                    Refusals.said(
                            player,
                            Text.key("helixcore.tree.points", "{points} skill point(s)")
                                    .with("points", view.points())));
            commands.set("#PanLeft.Disabled", !view.left());
            commands.set("#PanRight.Disabled", !view.right());
            commands.set("#PanUp.Disabled", !view.up());
            commands.set("#PanDown.Disabled", !view.down());

            commands.clear(LINES);
            for (int index = 0; index < view.lines().size(); index++) {
                TreeSession.Line line = view.lines().get(index);
                String row = LINES + "[" + index + "]";
                commands.append(LINES, look.layout("TreeLink.ui"));
                commands.setObject(row + ".Anchor", anchor(line.x(), line.y(), line.width(), line.height()));
                commands.set(row + " #Lit.Visible", line.lit());
            }

            commands.clear(NODES);
            for (int index = 0; index < view.nodes().size(); index++) {
                TreeSession.Node node = view.nodes().get(index);
                String row = NODES + "[" + index + "]";
                boolean has = node.mark() == TreeSession.Mark.BOUGHT || node.mark() == TreeSession.Mark.PARTLY;
                commands.append(NODES, look.layout("TreeNode.ui"));
                commands.setObject(row + ".Anchor", anchor(node.x(), node.y(), TreeSession.CELL, TreeSession.CELL));
                commands.set(row + " #On.Visible", has);
                commands.set(row + " #Sel.Visible", node.chosen());
                commands.set(row + " #Lock.Visible", node.mark() == TreeSession.Mark.LOCKED);
                String icon = HytaleIcons.path(node.icon(), 16);
                commands.set(row + " #Icon.Visible", !icon.isEmpty());
                if (!icon.isEmpty()) {
                    commands.set(row + " #Icon.Background", icon);
                }
                commands.set(row + " #BadgeBox.Visible", !node.badge().isEmpty());
                commands.set(row + " #Badge.Text", node.badge());
                commands.set(row + " #Name.Text", node.name());
                click(events, row + " #Button", "node|" + node.id());
            }

            TreeSession.Detail detail = view.detail();
            commands.set("#DetailTitle.Text", detail.title().isEmpty() ? view.title() : detail.title());
            commands.set("#DetailBody.Text", detail.description());
            for (int line = 0; line < TreeSession.FACTS; line++) {
                commands.set(
                        "#Fact" + (line + 1) + ".Text",
                        line < detail.facts().size() ? detail.facts().get(line) : "");
            }
            commands.set("#Notice.Text", view.notice());
            commands.set("#Buy.Visible", !detail.button().isEmpty());
            commands.set("#Buy.Text", detail.button());
        }

        private static Anchor anchor(int x, int y, int width, int height) {
            Anchor anchor = new Anchor();
            anchor.setLeft(Value.of(x));
            anchor.setTop(Value.of(y));
            anchor.setWidth(Value.of(width));
            anchor.setHeight(Value.of(height));
            return anchor;
        }

        private static void click(UIEventBuilder events, String selector, String action) {
            events.addEventBinding(CustomUIEventBindingType.Activating, selector, EventData.of(Event.ACTION, action));
        }
    }

    /** What a click sends back: the action of the button. */
    public static final class Event {

        static final String ACTION = "Action";
        static final BuilderCodec<Event> CODEC = BuilderCodec.builder(Event.class, Event::new)
                .append(new KeyedCodec<>(ACTION, Codec.STRING), (event, value) -> event.action = value, e -> e.action)
                .add()
                .build();

        private String action;
    }
}
