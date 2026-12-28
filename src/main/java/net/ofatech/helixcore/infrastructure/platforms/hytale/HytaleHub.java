package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.hud.Droppable;
import net.ofatech.helixcore.application.hud.HubSession;
import net.ofatech.helixcore.application.hud.LateAnswer;
import net.ofatech.helixcore.domain.model.hud.Theme;

/**
 * Opens the character hub as a custom page: a rail of tabs and a table of cards. What the tabs hold and what a
 * click does is all in {@link HubSession}; this class only draws it in the look of the theme.
 */
public final class HytaleHub {

    private static final String TABS = "#Tabs";
    private static final String CARDS = "#Cards";

    private final Function<PlayerId, HubSession> sessions;
    private final Function<PlayerId, Theme> theme;
    private final BiConsumer<String, PlayerId> others;
    private final BiConsumer<String, Throwable> errors;
    private final java.util.concurrent.Executor slow;

    /**
     * @param sessions makes the hub of a player who opens it
     * @param theme the look to draw with, asked when the page opens
     * @param others opens another page by name ({@code accessories} or {@code wheel}) in place of the hub
     * @param errors receives what went wrong while opening or drawing
     * @param slow runs the presses that save a file or wait for a world
     */
    public HytaleHub(
            Function<PlayerId, HubSession> sessions,
            Function<PlayerId, Theme> theme,
            BiConsumer<String, PlayerId> others,
            BiConsumer<String, Throwable> errors,
            java.util.concurrent.Executor slow) {
        this.sessions = sessions;
        this.theme = theme;
        this.others = others;
        this.errors = errors;
        this.slow = slow;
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
                            .openCustomPage(entity, store, new Page(playerRef, player, sessions.apply(player)));
                }
            } catch (RuntimeException e) {
                errors.accept("Could not open the hub of " + playerRef.getUsername(), e);
            }
        });
    }

    private final class Page extends InteractiveCustomUIPage<Event> {

        private final PlayerId player;
        private final HubSession session;
        private volatile boolean dismissed;
        // Kept for the life of the page: a look changed while it is open would mix two sets of layouts.
        private final Theme look;

        Page(PlayerRef playerRef, PlayerId player, HubSession session) {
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
            commands.append(look.layout("Hub.ui"));
            click(events, "#Wheel", HubSession.OPEN_WHEEL);
            click(events, "#Accessories", HubSession.OPEN_ACCESSORIES);
            click(events, "#CloseButton", "close");
            commands.set("#Wheel.Text", Refusals.said(player, Text.key("helixcore.hub.button_wheel", "Skill wheel")));
            commands.set(
                    "#Accessories.Text",
                    Refusals.said(player, Text.key("helixcore.hub.button_accessories", "Accessories")));
            commands.set("#CloseButton.Text", Refusals.said(player, Text.key("helixcore.hub.button_close", "Close")));
            draw(commands, events, session.view(), look);
        }

        @Override
        public void handleDataEvent(
                @Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Event event) {
            try {
                if (event.action == null || event.action.equals("close")) {
                    dismissed = true;
                    close();
                    return;
                }
                HubSession.View next = session.act(event.action, event.text == null ? "" : event.text);
                if (!next.open().isEmpty()) {
                    // Opening the other page replaces this one.
                    dismissed = true;
                    others.accept(next.open(), player);
                    return;
                }
                try {
                    UICommandBuilder commands = new UICommandBuilder();
                    UIEventBuilder events = new UIEventBuilder();
                    draw(commands, events, next, look);
                    sendUpdate(commands, events, false);
                    if (next.work() != null) {
                        later(ref, store, next.work());
                    }
                } catch (Throwable unsent) {
                    Droppable.drop(next.work());
                    throw unsent;
                }
            } catch (RuntimeException e) {
                errors.accept("The hub of " + playerRef.getUsername() + " failed on " + event.action, e);
                dismissed = true;
                close();
            }
        }

        @Override
        public void onDismiss(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store) {
            dismissed = true;
        }

        // Saves and waits for worlds off this thread, then says what happened, once.
        private void later(Ref<EntityStore> ref, Store<EntityStore> store, Supplier<String> work) {
            World world = store.getExternalData().getWorld();
            LateAnswer.give(
                    work,
                    slow,
                    world::execute,
                    CompletableFuture.delayedExecutor(3, TimeUnit.SECONDS),
                    () -> !dismissed
                            && playerRef.getReference() != null
                            && playerRef.getReference().isValid()
                            && playerRef.getReference().getStore() == store,
                    said -> {
                        UICommandBuilder commands = new UICommandBuilder();
                        UIEventBuilder events = new UIEventBuilder();
                        draw(commands, events, session.told(said), look);
                        sendUpdate(commands, events, false);
                    },
                    said -> {
                        if (!said.isEmpty()) {
                            playerRef.sendMessage(Message.raw(said));
                        }
                    },
                    () -> HytalePlayers.words(player, HxCommand.PRESS_FAILED),
                    e -> errors.accept("A press in the hub of " + playerRef.getUsername() + " failed", e));
        }

        private static void draw(UICommandBuilder commands, UIEventBuilder events, HubSession.View view, Theme look) {
            commands.clear(TABS);
            for (int index = 0; index < view.tabs().size(); index++) {
                HubSession.TabView tab = view.tabs().get(index);
                String button = TABS + "[" + index + "] #Button";
                commands.append(TABS, look.layout("HubTab.ui"));
                commands.set(button + ".Text", tab.name());
                commands.set(button + ".Disabled", tab.chosen());
                click(events, button, "tab|" + tab.id());
            }

            HubSession.Page page = view.page();
            commands.set("#Title.Text", page.title());
            commands.set("#Subtitle.Text", page.subtitle());
            commands.set("#Numeral.Text", page.numeral());
            commands.set("#NumeralLabel.Text", page.numeral().isEmpty() ? "" : page.numeralLabel());
            commands.set("#Notice.Text", view.notice());
            HytaleHuds.bars(commands, "#Bars", look.layout("HubBar.ui"), 320, page.bars());

            commands.clear(CARDS);
            for (int index = 0; index < page.cards().size(); index++) {
                HubSession.Card card = page.cards().get(index);
                String row = CARDS + "[" + index + "]";
                commands.append(CARDS, look.layout("HubCard.ui"));
                commands.set(row + " " + mark(card) + ".Visible", true);
                commands.set(row + " #Title.Text", card.title());
                commands.set(row + " #Corner.Text", card.corner());
                commands.set(row + " #Body.Text", card.body());
                commands.set(row + " #Note.Text", card.note());
                commands.set(row + " #Act.Visible", !card.button().isEmpty());
                if (!card.button().isEmpty()) {
                    commands.set(row + " #Act.Text", card.button());
                    if (card.asksText()) {
                        commands.set(row + " #Typing.Visible", true);
                        events.addEventBinding(
                                CustomUIEventBindingType.Activating,
                                row + " #Act",
                                EventData.of(Event.ACTION, card.action()).append(Event.TEXT, row + " #Input.Value"));
                    } else {
                        click(events, row + " #Act", card.action());
                    }
                }
            }
        }

        // Done and locked show before the kind, so the state reads first; otherwise the gem of the suit.
        private static String mark(HubSession.Card card) {
            if (card.mark() == HubSession.Mark.DONE) {
                return "#Done";
            }
            if (card.mark() == HubSession.Mark.LOCKED) {
                return "#Lock";
            }
            return switch (card.suit()) {
                case RED -> "#GemRed";
                case BLUE -> "#GemBlue";
                case GREEN -> "#GemGreen";
                case VIOLET -> "#GemViolet";
                case GOLD -> "#GemGold";
            };
        }

        private static void click(UIEventBuilder events, String selector, String action) {
            events.addEventBinding(CustomUIEventBindingType.Activating, selector, EventData.of(Event.ACTION, action));
        }
    }

    /** What a click sends back: the action of the button. */
    public static final class Event {

        static final String ACTION = "Action";
        static final String TEXT = "@Text";
        static final BuilderCodec<Event> CODEC = BuilderCodec.builder(Event.class, Event::new)
                .append(new KeyedCodec<>(ACTION, Codec.STRING), (event, value) -> event.action = value, e -> e.action)
                .add()
                .append(new KeyedCodec<>(TEXT, Codec.STRING), (event, value) -> event.text = value, e -> e.text)
                .add()
                .build();

        private String action;
        private String text;

        String action() {
            return action;
        }
    }
}
