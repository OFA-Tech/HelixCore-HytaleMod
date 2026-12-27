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
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.hud.RacePick;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.hud.Theme;

/** The page a new character picks their race on: one button per race, then per option of each gene to choose. */
public final class HytaleRacePicker {

    private static final String LIST = "#List";

    private final BiFunction<PlayerId, RacePick.Done, String> pick;
    private final BiConsumer<String, Throwable> errors;
    private final Function<PlayerId, Theme> theme;

    /**
     * @param pick gives a player the race they picked and answers with one line to show them
     * @param theme the look to draw with, asked when the page opens
     * @param errors receives what went wrong while opening or picking
     */
    public HytaleRacePicker(
            BiFunction<PlayerId, RacePick.Done, String> pick,
            Function<PlayerId, Theme> theme,
            BiConsumer<String, Throwable> errors) {
        this.theme = theme;
        this.pick = pick;
        this.errors = errors;
    }

    /**
     * @param player who picks
     * @param races the races to offer, in the order to show them
     */
    private volatile java.util.function.IntSupplier most = () -> 1;

    /**
     * @param most how many races one character can be of on this page
     */
    public void mixing(java.util.function.IntSupplier most) {
        this.most = most;
    }

    private volatile BiFunction<String, String, Optional<net.ofatech.helixcore.domain.model.power.Contribution.Look>>
            colours = (gene, allele) -> Optional.empty();

    /** @param colours the colour an allele gives, asked by gene id and allele id */
    public void colouredBy(
            BiFunction<String, String, Optional<net.ofatech.helixcore.domain.model.power.Contribution.Look>> colours) {
        this.colours = colours;
    }

    private volatile java.util.function.Function<
                    PlayerId, BiFunction<String, java.util.Map<String, String>, RacePick.Preview>>
            previews = player -> (race, choices) -> new RacePick.Preview(java.util.Map.of(), List.of(), false);

    /** @param previews what a race gives, asked by race id and the alleles picked so far */
    public void showing(
            java.util.function.Function<PlayerId, BiFunction<String, java.util.Map<String, String>, RacePick.Preview>>
                    previews) {
        this.previews = previews;
    }

    public void open(PlayerId player, List<Race> races) {
        show(player, races, done -> pick.apply(player, done), null);
    }

    /**
     * The same page for a character starting over.
     *
     * @param done gives the player the race they confirmed and answers with one line to show them
     * @param twice what makes Confirm be pressed twice
     */
    public void openReset(
            PlayerId player,
            List<Race> races,
            java.util.function.Function<RacePick.Done, String> done,
            net.ofatech.helixcore.application.Confirmations twice) {
        show(player, races, done, twice);
    }

    private void show(
            PlayerId player,
            List<Race> races,
            java.util.function.Function<RacePick.Done, String> finish,
            net.ofatech.helixcore.application.Confirmations twice) {
        HytalePlayers.tell(player, (playerRef, entity, store, world) -> {
            try {
                Player component = store.getComponent(entity, Player.getComponentType());
                if (component != null) {
                    component
                            .getPageManager()
                            .openCustomPage(
                                    entity,
                                    store,
                                    new Page(
                                            playerRef,
                                            new RacePick(player, races, most.getAsInt())
                                                    .colouredBy(colours)
                                                    .showing(previews.apply(player))
                                                    .resetting(twice),
                                            finish));
                }
            } catch (RuntimeException e) {
                errors.accept("Could not open the race picker of " + playerRef.getUsername(), e);
            }
            return null;
        });
    }

    private final class Page extends InteractiveCustomUIPage<Event> {

        private final RacePick session;
        private final Theme look;

        private final java.util.function.Function<RacePick.Done, String> finish;

        Page(PlayerRef playerRef, RacePick session, java.util.function.Function<RacePick.Done, String> finish) {
            super(playerRef, CustomPageLifetime.CanDismiss, Event.CODEC);
            this.look = theme.apply(PlayerId.of(playerRef.getUuid()));
            this.session = session;
            this.finish = finish;
        }

        @Override
        public void build(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull UICommandBuilder commands,
                @Nonnull UIEventBuilder events,
                @Nonnull Store<EntityStore> store) {
            commands.append(look.layout("RacePicker.ui"));
            commands.set(
                    "#Heading.Text",
                    Refusals.said(
                            PlayerId.of(playerRef.getUuid()), Text.key("helixcore.race.heading", "Choose your race")));
            draw(commands, events, session.view(), look.layout("RaceRow.ui"), look.layout("RaceLine.ui"));
        }

        @Override
        public void handleDataEvent(
                @Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Event event) {
            try {
                if (event.option == null) {
                    close();
                    return;
                }
                Optional<RacePick.Done> done = session.click(event.option);
                if (done.isPresent()) {
                    playerRef.sendMessage(Message.raw(finish.apply(done.get())));
                    close();
                } else {
                    UICommandBuilder commands = new UICommandBuilder();
                    UIEventBuilder events = new UIEventBuilder();
                    draw(commands, events, session.view(), look.layout("RaceRow.ui"), look.layout("RaceLine.ui"));
                    sendUpdate(commands, events, false);
                }
            } catch (RuntimeException e) {
                errors.accept("The race picker of " + playerRef.getUsername() + " failed on " + event.option, e);
                close();
            }
        }

        private static void draw(
                UICommandBuilder commands, UIEventBuilder events, RacePick.View view, String row, String line) {
            commands.set("#Info.Text", view.info());
            commands.clear(LIST);
            for (int index = 0; index < view.options().size(); index++) {
                String button = LIST + "[" + index + "] #Button";
                commands.append(LIST, row);
                commands.set(button + ".Text", view.options().get(index).label());
                String swatch = LIST + "[" + index + "] #Swatch";
                view.options().get(index).colour().flatMap(SkinColours::hex).ifPresent(hex -> {
                    commands.set(swatch + ".Background", hex);
                    commands.set(swatch + ".Visible", true);
                });
                events.addEventBinding(
                        CustomUIEventBindingType.Activating,
                        button,
                        EventData.of(Event.OPTION, view.options().get(index).id()));
            }
            // Under the buttons, in the same scrolling list, however much a race gives.
            for (int index = 0; index < view.gives().size(); index++) {
                int at = view.options().size() + index;
                commands.append(LIST, line);
                commands.set(LIST + "[" + at + "] #Line.Text", view.gives().get(index));
            }
        }
    }

    /** What a click sends back: the id of the button. */
    public static final class Event {

        static final String OPTION = "Option";
        static final BuilderCodec<Event> CODEC = BuilderCodec.builder(Event.class, Event::new)
                .append(new KeyedCodec<>(OPTION, Codec.STRING), (event, value) -> event.option = value, e -> e.option)
                .add()
                .build();

        private String option;
    }
}
