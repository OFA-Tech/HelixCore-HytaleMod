package net.ofatech.helixcore.application.hud;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.hud.BarView;

/**
 * One player's open character hub: which tab is shown and what the last click answered. Every tab is a list of
 * cards, so one page layout serves levels, skills, quests, the shop, groups and summons.
 */
public final class HubSession {

    /** Opens the accessories page in place of the hub. */
    public static final String OPEN_ACCESSORIES = "open|accessories";

    /** Opens the skill wheel in place of the hub. */
    public static final String OPEN_WHEEL = "open|wheel";

    /** Opens the race picker in place of the hub. */
    public static final String OPEN_RACES = "open|races";

    /** The colour family of a card; the theme decides the real colour. */
    public enum Suit {
        RED,
        BLUE,
        GREEN,
        VIOLET,
        GOLD
    }

    /** What state a card is in. It is always also said in words on the card. */
    public enum Mark {
        PLAIN,
        LIVE,
        DONE,
        LOCKED
    }

    /**
     * One card.
     *
     * @param suit its colour family
     * @param title its name
     * @param corner the short value in its corner, such as a cost or a count; may be empty
     * @param body what it is or what it needs; may be empty
     * @param mark its state
     * @param note the state in words, such as "Bought"; may be empty
     * @param button the label of its button; empty if it has none
     * @param action what the button sends to {@link HubSession#act}
     * @param danger whether the button destroys something, and so must be pressed twice
     */
    public record Card(
            Suit suit,
            String title,
            String corner,
            String body,
            Mark mark,
            String note,
            String button,
            String action,
            boolean danger,
            String stakes,
            boolean asksText) {

        public Card(
                Suit suit,
                String title,
                String corner,
                String body,
                Mark mark,
                String note,
                String button,
                String action,
                boolean danger,
                String stakes) {
            this(suit, title, corner, body, mark, note, button, action, danger, stakes, false);
        }

        /** A card with a text field beside its button, for a name. */
        public static Card typed(
                Suit suit, String title, String corner, String body, Mark mark, String button, String action) {
            return new Card(suit, title, corner, body, mark, "", button, action, false, "", true);
        }

        /** A card whose button does the same thing whenever it is pressed. */
        public Card(
                Suit suit,
                String title,
                String corner,
                String body,
                Mark mark,
                String note,
                String button,
                String action,
                boolean danger) {
            this(suit, title, corner, body, mark, note, button, action, danger, "");
        }

        /** A card with nothing to press. */
        public static Card show(Suit suit, String title, String corner, String body, Mark mark, String note) {
            return new Card(suit, title, corner, body, mark, note, "", "", false);
        }

        /** A card with one button. */
        public static Card press(
                Suit suit, String title, String corner, String body, Mark mark, String button, String action) {
            return new Card(suit, title, corner, body, mark, "", button, action, false);
        }
    }

    /**
     * What a tab shows.
     *
     * @param title the heading
     * @param subtitle one line under it; may be empty
     * @param numeral the one large number of the tab, such as the level; may be empty
     * @param numeralLabel what the number counts
     * @param bars the bars under the heading
     * @param cards the cards, in order
     */
    public record Page(
            String title, String subtitle, String numeral, String numeralLabel, List<BarView> bars, List<Card> cards) {

        public Page {
            bars = List.copyOf(bars);
            cards = List.copyOf(cards);
        }
    }

    /**
     * A press whose work saves a file or waits for a world, so it must not run on the thread of the page.
     *
     * @param meanwhile what to tell the player until it is done
     * @param work does it and says what happened; asked once, on any other thread
     */
    public record Slow(String meanwhile, Supplier<String> work) {}

    /** One tab of the hub. A content mod's own tab would implement this too. */
    public interface Tab {

        String id();

        String name();

        /** The name as this player reads it. */
        default String name(PlayerId player) {
            return name();
        }

        Page page(PlayerId player);

        /**
         * Does what a card's button asks.
         *
         * @return what to tell the player, such as "Bought Fangs" or why it failed
         */
        String act(PlayerId player, String action);

        /** As {@link #act}, for a tab that checks once more what the pressed card showed. */
        default String confirmed(PlayerId player, String action, String stakes) {
            return act(player, action);
        }

        /** For a press that is slow, or comes with what was typed on the card; empty for any other. */
        default Optional<Slow> slow(PlayerId player, String action, String stakes, String text) {
            return Optional.empty();
        }
    }

    /** A tab as drawn in the rail. */
    public record TabView(String id, String name, boolean chosen) {}

    /**
     * What to draw.
     *
     * @param tabs the rail
     * @param page the chosen tab
     * @param notice the answer to the last click; may be empty
     * @param open another page to open in place of the hub: {@code accessories}, {@code wheel} or empty
     */
    public record View(List<TabView> tabs, Page page, String notice, String open, Supplier<String> work) {}

    private static final long CONFIRM_SECONDS = 30;

    private final PlayerId player;
    private final List<Tab> tabs;
    private Tab chosen;
    private String notice = "";
    private String armed = "";
    private long armedUntil;
    private final Clock clock;

    /**
     * @param player whose hub this is
     * @param tabs the tabs, in rail order; at least one
     */
    public HubSession(PlayerId player, List<Tab> tabs) {
        this(player, tabs, Clock.systemUTC());
    }

    public HubSession(PlayerId player, List<Tab> tabs, Clock clock) {
        this.clock = clock;
        if (tabs.isEmpty()) {
            throw new IllegalArgumentException("The hub needs at least one tab");
        }
        this.player = player;
        this.tabs = List.copyOf(tabs);
        this.chosen = tabs.get(0);
    }

    /** Shows a warning under every view while the player's progress is not being kept. */
    public HubSession keeping(java.util.function.Predicate<PlayerId> keeps) {
        this.keeps = keeps;
        return this;
    }

    private java.util.function.Predicate<PlayerId> keeps = player -> true;

    private String warned(String said) {
        if (keeps.test(player)) {
            return said;
        }
        String warning = Refusals.said(
                player, Text.key("helixcore.command.not_saved", "Your progress is not being kept. Tell an admin."));
        return said.isEmpty() ? warning : said + " " + warning;
    }

    public View view() {
        return view("");
    }

    /**
     * Handles a click.
     *
     * @param action {@code tab|<id>}, {@link #OPEN_ACCESSORIES}, {@link #OPEN_WHEEL} or the action of a card
     */
    public View act(String action) {
        return act(action, "");
    }

    /** As {@link #act(String)}, with what was typed on the pressed card. */
    public View act(String action, String text) {
        if (action.startsWith("open|")) {
            return view(action.substring(5));
        }
        if (action.startsWith("tab|")) {
            tabs.stream()
                    .filter(tab -> tab.id().equals(action.substring(4)))
                    .findFirst()
                    .ifPresent(tab -> chosen = tab);
            notice = "";
            armed = "";
            return view("");
        }
        Page read = chosen.page(player);
        Card card = read.cards().stream()
                .filter(shown -> !shown.action().isEmpty() && shown.action().equals(action))
                .findFirst()
                .orElse(null);
        if (card == null) {
            // The page changed under the click, for example a quest that was just claimed elsewhere.
            notice = Refusals.said(player, Text.key("helixcore.hub.gone", "That is no longer available."));
            armed = "";
        } else if (card.danger() && !confirmed(card)) {
            // A second press counts while it would still do what the first one showed.
            armed = card.action() + "\n" + card.stakes();
            armedUntil = clock.instant().getEpochSecond() + CONFIRM_SECONDS;
            notice = Refusals.said(
                    player,
                    Text.key("helixcore.hub.press_again", "Press {button} again to confirm.")
                            .with("button", card.button()));
        } else {
            armed = "";
            String stakes = card.danger() ? card.stakes() : "";
            Optional<Slow> slow = chosen.slow(player, action, stakes, text);
            if (slow.isPresent()) {
                notice = slow.get().meanwhile();
                Supplier<String> work = slow.get().work();
                try {
                    return view("", work, read);
                } catch (Throwable undrawn) {
                    Droppable.drop(work);
                    throw undrawn;
                }
            }
            notice = chosen.confirmed(player, action, stakes);
            return view("");
        }
        // Nothing was done, so what was just read still holds: a long page is read once for each press.
        return view("", null, read);
    }

    /** What became of a slow press, once it is done. */
    public View told(String said) {
        notice = said;
        armed = "";
        return view("");
    }

    private boolean confirmed(Card card) {
        return armed.equals(card.action() + "\n" + card.stakes())
                && clock.instant().getEpochSecond() <= armedUntil;
    }

    private View view(String open) {
        return view(open, null);
    }

    private View view(String open, Supplier<String> work) {
        return view(open, work, chosen.page(player));
    }

    private View view(String open, Supplier<String> work, Page page) {
        List<TabView> rail = new ArrayList<>();
        tabs.forEach(tab -> rail.add(new TabView(tab.id(), tab.name(player), tab == chosen)));
        return new View(rail, page, warned(notice), open, work);
    }
}
