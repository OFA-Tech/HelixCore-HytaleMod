package net.ofatech.helixcore.application.hud;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;

/**
 * One open skill wheel: what it shows and what each click does. Three rings, as in SupernaturalBloodlines: the
 * categories inside, the groups of the chosen category in the middle (only when it has more than one), the powers
 * of the chosen group outside, twelve to a page. It draws nothing; the platform draws the cells it returns and
 * sends back the action of the cell that was clicked.
 */
public final class WheelSession {

    /** How many powers the outer ring shows at once. */
    public static final int PAGE = 12;

    /** The size of the square the rings are drawn in, and of a cell on each ring. */
    public static final int SIZE = 640;

    private static final int CELL_HEIGHT = 40;
    private static final int[] RADIUS = {95, 185, 280};
    private static final int[] WIDTH = {100, 110, 120};

    /**
     * One clickable cell.
     *
     * @param label the text on it
     * @param action what to send back when it is clicked; hovering sends it too for the two inner rings
     * @param assign what to send back when it is right-clicked, or empty if right-clicking does nothing
     * @param x the left edge, from the left of the square
     * @param y the top edge, from the top of the square
     * @param width the cell's width
     * @param height the cell's height
     * @param chosen whether this is the chosen category or group
     */
    public record Cell(
            String label, String action, String assign, int x, int y, int width, int height, boolean chosen) {}

    /**
     * What the wheel shows.
     *
     * @param info one line about what is going on
     * @param cells every cell of every ring
     * @param picking whether the row of slots to put a power in is showing
     * @param pages how many pages the outer ring has
     * @param close whether the wheel should close now
     */
    public record View(String info, List<Cell> cells, boolean picking, int pages, boolean close) {}

    private record Entry(Ability ability, AbilityInstance instance, int slot) {}

    private final PlayerId player;
    private final AbilitiesApi abilities;
    private final Clock clock;
    private String category = "";
    private String group = "";
    private int page;
    private String picking;
    private String info = "Click a power to use it. Right-click it to put it in a slot.";

    public WheelSession(PlayerId player, AbilitiesApi abilities, Clock clock) {
        this.player = player;
        this.abilities = abilities;
        this.clock = clock;
    }

    public View view() {
        return view(false);
    }

    /**
     * Handles a click or hover.
     *
     * @param action the action of the cell, or {@code put:<slot>}, {@code page:<+1 or -1>} or {@code cancel}
     * @return what the wheel shows afterwards
     */
    public View act(String action) {
        String value = action.substring(action.indexOf(':') + 1);
        boolean close = false;
        if (action.startsWith("cat:")) {
            if (!value.equals(category)) {
                category = value;
                group = "";
                page = 0;
            }
        } else if (action.startsWith("grp:")) {
            if (!value.equals(group)) {
                group = value;
                page = 0;
            }
        } else if (action.startsWith("page:")) {
            page += Integer.parseInt(value);
        } else if (action.startsWith("pick:")) {
            picking = value;
            info = "Pick a slot for " + name(value) + ".";
        } else if (action.startsWith("put:") && picking != null) {
            int slot = Integer.parseInt(value);
            Result<Ability> put = abilities.setSlot(player, slot, picking);
            info = put.isSuccess()
                    ? name(picking) + " is in slot " + slot + "."
                    : put.error().description();
            picking = null;
        } else if (action.equals("cancel")) {
            picking = null;
            info = "";
        } else if (action.startsWith("use:")) {
            Result<AbilityUse> use = abilities.use(player, value);
            if (use.isSuccess()) {
                // An instant power closes the wheel; a switch stays so the player sees it flip.
                close = use.value().kind() == AbilityUse.Kind.PRESSED;
                info = name(value) + (use.value().kind() == AbilityUse.Kind.TOGGLED_OFF ? " is off." : " used.");
            } else {
                info = use.error().description();
            }
        }
        return view(close);
    }

    private View view(boolean close) {
        Instant now = clock.instant();
        PlayerAbilities mine = abilities.of(player);
        // category -> group -> powers, each in name order
        Map<String, Map<String, Map<String, Entry>>> tree = new TreeMap<>();
        for (String id : mine.granted()) {
            Optional<Ability> found = abilities.find(id);
            if (found.isEmpty()) {
                continue;
            }
            Ability ability = found.get();
            int slot = mine.slots().entrySet().stream()
                    .filter(entry -> entry.getValue().equals(id))
                    .mapToInt(Map.Entry::getKey)
                    .min()
                    .orElse(0);
            tree.computeIfAbsent(ability.category(), key -> new TreeMap<>())
                    .computeIfAbsent(ability.group(), key -> new TreeMap<>())
                    .put(ability.displayName() + "|" + id, new Entry(ability, mine.instance(id), slot));
        }
        List<Cell> cells = new ArrayList<>();
        if (tree.isEmpty()) {
            return new View("You have no powers yet.", cells, false, 1, close);
        }
        if (!tree.containsKey(category)) {
            category = tree.keySet().iterator().next();
            group = "";
            page = 0;
        }
        List<String> categories = List.copyOf(tree.keySet());
        for (int index = 0; index < categories.size(); index++) {
            String name = categories.get(index);
            cells.add(cell(0, index, categories.size(), name, "cat:" + name, "", name.equals(category)));
        }
        Map<String, Map<String, Entry>> groups = tree.get(category);
        if (!groups.containsKey(group)) {
            group = groups.keySet().iterator().next();
            page = 0;
        }
        if (groups.size() > 1) {
            List<String> names = List.copyOf(groups.keySet());
            for (int index = 0; index < names.size(); index++) {
                String name = names.get(index);
                cells.add(cell(
                        1,
                        index,
                        names.size(),
                        name.isEmpty() ? "General" : name,
                        "grp:" + name,
                        "",
                        name.equals(group)));
            }
        }
        List<Entry> powers = List.copyOf(groups.get(group).values());
        int pages = Math.max(1, (powers.size() + PAGE - 1) / PAGE);
        page = Math.floorMod(page, pages);
        List<Entry> shown = powers.subList(page * PAGE, Math.min(powers.size(), (page + 1) * PAGE));
        for (int index = 0; index < shown.size(); index++) {
            Entry entry = shown.get(index);
            String id = entry.ability().id();
            cells.add(cell(2, index, shown.size(), label(entry, now), "use:" + id, "pick:" + id, false));
        }
        return new View(info, cells, picking != null, pages, close);
    }

    private static String label(Entry entry, Instant now) {
        String state = "";
        if (entry.instance().toggled()) {
            state = " [ON]";
        } else if (now.isBefore(entry.instance().cooldownUntil())) {
            long millis =
                    Duration.between(now, entry.instance().cooldownUntil()).toMillis();
            state = " (" + (millis + 999) / 1000 + "s)";
        } else if (entry.ability().activation() == Activation.TOGGLE) {
            state = " [off]";
        }
        return (entry.slot() > 0 ? entry.slot() + ". " : "") + entry.ability().displayName() + state;
    }

    private String name(String abilityId) {
        return abilities.find(abilityId).map(Ability::displayName).orElse(abilityId);
    }

    /** Places a cell on a ring: the first at the top, the rest clockwise, evenly spaced. */
    private static Cell cell(
            int ring, int index, int count, String label, String action, String assign, boolean chosen) {
        double angle = 2 * Math.PI * index / count;
        int x = (int) Math.round(SIZE / 2.0 + RADIUS[ring] * Math.sin(angle) - WIDTH[ring] / 2.0);
        int y = (int) Math.round(SIZE / 2.0 - RADIUS[ring] * Math.cos(angle) - CELL_HEIGHT / 2.0);
        return new Cell(label, action, assign, x, y, WIDTH[ring], CELL_HEIGHT, chosen);
    }
}
