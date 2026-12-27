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
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.ability.AbilitiesBuiltIns;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;

/**
 * One open skill wheel: what it shows and what each click does. Three rings, as in SupernaturalBloodlines: the
 * categories inside, the groups of the chosen category in the middle (only when it has more than one), the powers
 * of the chosen group outside, twelve to a page. The centre repeats the last power used. It draws nothing; the platform draws the cells it returns and
 * sends back the action of the cell that was clicked.
 */
public final class WheelSession {

    /** How many powers the outer ring shows at once. */
    public static final int PAGE = 12;

    /** The size of the square the rings are drawn in, and of a cell on each ring. */
    public static final int SIZE = 756;

    // The Skill Wheel W3 design at 3 pixels a texel: chips on the two inner rings, icon cells on the outer one.
    private static final int[] RADIUS = {102, 207, 321, 0};
    private static final int[] WIDTH = {96, 132, 108, 108};
    private static final int[] HEIGHT = {36, 36, 108, 108};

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
     * @param ring 0 for a category, 1 for a group, 2 for a power, 3 for the last power used, in the centre
     * @param hover what to send back when the mouse enters it, or empty
     * @param icon the power's picture as {@code Ability.icon()} gives it; empty if it has none
     * @param badge what the power is doing, short: {@code ON}, {@code 30s}, or empty
     */
    public record Cell(
            String label,
            String action,
            String assign,
            int x,
            int y,
            int width,
            int height,
            boolean chosen,
            int ring,
            String hover,
            String icon,
            String badge) {}

    /**
     * The power under the mouse, for the side panel. Every text is empty until a power was pointed at.
     *
     * @param title its name
     * @param kind its category and group
     * @param how how it is used: pressed or switched
     * @param cost what a use costs
     * @param state what it is doing now
     * @param slot the slot it is in
     * @param mastery the player's mastery of it; empty if it has none
     * @param mode the mode it is in; empty if it has no modes
     * @param id the ability's id; empty when no power was pointed at
     */
    public record Detail(
            String title,
            String kind,
            String how,
            String cost,
            String state,
            String slot,
            String mastery,
            String mode,
            String id,
            String about,
            String tree) {

        static final Detail NONE = new Detail("", "", "", "", "", "", "", "", "", "", "");
    }

    /**
     * What the wheel shows.
     *
     * @param info one line about what is going on
     * @param cells every cell of every ring
     * @param picking whether the row of slots to put a power in is showing
     * @param pages how many pages the outer ring has
     * @param close whether the wheel should close now
     * @param detail the power under the mouse
     */
    public record View(String info, List<Cell> cells, boolean picking, int pages, boolean close, Detail detail) {}

    private record Entry(Ability ability, AbilityInstance instance, int slot) {}

    private final PlayerId player;
    private final AbilitiesApi abilities;
    private final Clock clock;
    private final java.util.function.UnaryOperator<String> upgrades;
    private String category = "";
    private String group = "";
    private int page;
    private String picking;
    private String seen = "";
    private String info;

    public WheelSession(PlayerId player, AbilitiesApi abilities, Clock clock) {
        this(player, abilities, clock, ability -> "");
    }

    /**
     * @param upgrades the id of the skill tree that upgrades an ability, or empty if it has none
     */
    public WheelSession(
            PlayerId player, AbilitiesApi abilities, Clock clock, java.util.function.UnaryOperator<String> upgrades) {
        this.player = player;
        this.abilities = abilities;
        this.clock = clock;
        this.upgrades = upgrades;
        this.info = Refusals.said(
                player,
                Text.key("helixcore.wheel.intro", "Click a power to use it. Right-click it to put it in a slot."));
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
        } else if (action.startsWith("see:")) {
            seen = value;
        } else if (action.startsWith("mode:")) {
            Result<String> mode = abilities.nextMode(player, value);
            info = mode.isSuccess()
                    ? Refusals.said(
                            player,
                            Text.key("helixcore.wheel.mode_now", "{name} is now in the mode {mode}.")
                                    .with("name", name(value), "mode", mode.value()))
                    : Refusals.said(player, mode.error());
        } else if (action.startsWith("page:")) {
            page += Integer.parseInt(value);
        } else if (action.startsWith("pick:")) {
            picking = value;
            info = Refusals.said(
                    player,
                    Text.key("helixcore.wheel.pick_slot", "Pick a slot for {name}.")
                            .with("name", name(value)));
        } else if (action.startsWith("put:") && picking != null) {
            int slot = Integer.parseInt(value);
            Result<Ability> put = abilities.setSlot(player, slot, picking);
            info = put.isSuccess()
                    ? Refusals.said(
                            player,
                            Text.key("helixcore.wheel.in_slot_done", "{name} is in slot {slot}.")
                                    .with("name", name(picking), "slot", slot))
                    : Refusals.said(player, put.error());
            picking = null;
        } else if (action.equals("cancel")) {
            picking = null;
            info = "";
        } else if (action.startsWith("use:")) {
            Result<AbilityUse> use = abilities.use(player, value);
            if (use.isSuccess()) {
                // An instant power closes the wheel; a switch stays so the player sees it flip.
                AbilityUse.Kind kind = use.value().kind();
                close = kind == AbilityUse.Kind.PRESSED || kind == AbilityUse.Kind.RELEASED;
                info = kind == AbilityUse.Kind.TOGGLED_OFF
                        ? Refusals.said(
                                player,
                                Text.key("helixcore.wheel.off", "{name} is off.")
                                        .with("name", name(value)))
                        : kind == AbilityUse.Kind.CHARGING
                                ? Refusals.said(
                                        player,
                                        Text.key(
                                                        "helixcore.wheel.charging",
                                                        "{name} is charging; use it again to let it go.")
                                                .with("name", name(value)))
                                : Refusals.said(
                                        player,
                                        Text.key("helixcore.wheel.used", "{name} used.")
                                                .with("name", name(value)));
            } else {
                info = Refusals.said(player, use.error());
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
            return new View(
                    Refusals.said(player, Text.key("helixcore.wheel.no_powers", "You have no powers yet.")),
                    cells,
                    false,
                    1,
                    close,
                    Detail.NONE);
        }
        if (!tree.containsKey(category)) {
            category = tree.keySet().iterator().next();
            group = "";
            page = 0;
        }
        List<String> categories = List.copyOf(tree.keySet());
        for (int index = 0; index < categories.size(); index++) {
            String name = categories.get(index);
            cells.add(cell(0, index, categories.size(), name, "cat:" + name, "", name.equals(category), "", ""));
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
                        name.isEmpty()
                                ? Refusals.said(player, Text.key("helixcore.wheel.general", "General"))
                                : groupName(category, name),
                        "grp:" + name,
                        "",
                        name.equals(group),
                        "",
                        ""));
            }
        }
        List<Entry> powers = List.copyOf(groups.get(group).values());
        int pages = Math.max(1, (powers.size() + PAGE - 1) / PAGE);
        page = Math.floorMod(page, pages);
        List<Entry> shown = powers.subList(page * PAGE, Math.min(powers.size(), (page + 1) * PAGE));
        for (int index = 0; index < shown.size(); index++) {
            Entry entry = shown.get(index);
            String id = entry.ability().id();
            cells.add(cell(
                    2,
                    index,
                    shown.size(),
                    label(entry, now),
                    "use:" + id,
                    "pick:" + id,
                    false,
                    entry.ability().icon(),
                    badge(entry, now)));
        }
        List<Entry> all = tree.values().stream()
                .flatMap(byGroup -> byGroup.values().stream())
                .flatMap(byName -> byName.values().stream())
                .toList();
        // Only one the player still has: a power taken away is not named.
        abilities
                .lastUsed(player)
                .flatMap(id -> all.stream()
                        .filter(entry -> entry.ability().id().equals(id))
                        .findFirst())
                .ifPresent(entry -> cells.add(cell(
                        3,
                        0,
                        1,
                        label(entry, now),
                        "use:" + entry.ability().id(),
                        "pick:" + entry.ability().id(),
                        false,
                        entry.ability().icon(),
                        badge(entry, now))));
        Detail detail = all.stream()
                .filter(entry -> entry.ability().id().equals(seen))
                .findFirst()
                .map(entry -> detail(entry, now))
                .orElse(Detail.NONE);
        return new View(info, cells, picking != null, pages, close, detail);
    }

    private String label(Entry entry, Instant now) {
        String state = "";
        if (entry.instance().toggled()) {
            state = " [" + Refusals.said(player, Text.key("helixcore.wheel.on", "ON")) + "]";
        } else if (now.isBefore(entry.instance().cooldownUntil())) {
            long millis =
                    Duration.between(now, entry.instance().cooldownUntil()).toMillis();
            state = " (" + (millis + 999) / 1000 + "s)";
        } else if (entry.ability().activation() == Activation.TOGGLE) {
            state = " [" + Refusals.said(player, Text.key("helixcore.wheel.switch_off", "off")) + "]";
        }
        return (entry.slot() > 0 ? entry.slot() + ". " : "")
                + Refusals.said(player, entry.ability().nameText())
                + state;
    }

    private String badge(Entry entry, Instant now) {
        if (entry.instance().toggled()) {
            return Refusals.said(player, Text.key("helixcore.wheel.on", "ON"));
        }
        if (now.isBefore(entry.instance().cooldownUntil())) {
            return (Duration.between(now, entry.instance().cooldownUntil()).toMillis() + 999) / 1000 + "s";
        }
        return abilities.locked(player, entry.ability().id()).isPresent()
                ? Refusals.said(player, Text.key("helixcore.wheel.lock", "Lock"))
                : "";
    }

    private Detail detail(Entry entry, Instant now) {
        Ability ability = entry.ability();
        String badge = badge(entry, now);
        Optional<String> locked = abilities.locked(player, ability.id());
        String state = badge.isEmpty()
                ? Refusals.said(player, Text.key("helixcore.wheel.ready", "Ready"))
                : entry.instance().toggled()
                        ? Refusals.said(player, Text.key("helixcore.wheel.switched_on", "Switched on"))
                        : !now.isBefore(entry.instance().cooldownUntil()) && locked.isPresent()
                                ? Refusals.said(
                                        player,
                                        Text.key("helixcore.wheel.locked", "Locked: {reason}")
                                                .with("reason", locked.get()))
                                : Refusals.said(
                                        player,
                                        Text.key("helixcore.wheel.cooling", "Cooling down, {time}")
                                                .with("time", badge));
        return new Detail(
                Refusals.said(player, ability.nameText()),
                ability.group().isEmpty()
                        ? ability.category()
                        : ability.category() + " - " + groupName(ability.category(), ability.group()),
                ability.activation() == Activation.TOGGLE
                        ? Refusals.said(
                                player, Text.key("helixcore.wheel.how_toggle", "Toggle: stays on until used again"))
                        : ability.activation() == Activation.CHARGE
                                ? Refusals.said(
                                        player,
                                        Text.key(
                                                "helixcore.wheel.how_charge",
                                                "Charge: press to start, press again to let go"))
                                : Refusals.said(player, Text.key("helixcore.wheel.how_press", "Press: used at once")),
                ability.cost()
                        .map(cost -> Refusals.said(
                                player,
                                Text.key("helixcore.wheel.costs", "Costs {amount} {resource}")
                                        .with("amount", (long) cost.amount(), "resource", cost.resource())))
                        .orElse(Refusals.said(player, Text.key("helixcore.wheel.no_cost", "No cost"))),
                state,
                entry.slot() > 0
                        ? Refusals.said(
                                player,
                                Text.key("helixcore.wheel.slot_is", "In slot {slot}")
                                        .with("slot", entry.slot()))
                        : Refusals.said(player, Text.key("helixcore.wheel.no_slot", "In no slot")),
                ability.maxMastery() > 0
                        ? Refusals.said(
                                player,
                                Text.key("helixcore.wheel.mastery", "Mastery {now} / {most}")
                                        .with("now", (long) entry.instance().mastery(), "most", (long)
                                                ability.maxMastery()))
                        : "",
                ability.mode(entry.instance()),
                ability.id(),
                Refusals.said(player, ability.descriptionText()),
                upgrades.apply(ability.id()));
    }

    private String name(String abilityId) {
        return abilities
                .find(abilityId)
                .map(ability -> Refusals.said(player, ability.nameText()))
                .orElse(abilityId);
    }

    /** Places a cell on a ring: the first at the top, the rest clockwise, evenly spaced. */
    private static Cell cell(
            int ring,
            int index,
            int count,
            String label,
            String action,
            String assign,
            boolean chosen,
            String icon,
            String badge) {
        double angle = 2 * Math.PI * index / count;
        int x = (int) Math.round(SIZE / 2.0 + RADIUS[ring] * Math.sin(angle) - WIDTH[ring] / 2.0);
        int y = (int) Math.round(SIZE / 2.0 - RADIUS[ring] * Math.cos(angle) - HEIGHT[ring] / 2.0);
        // The two inner rings open on hover; a power shows itself in the side panel.
        String hover = ring >= 2 ? "see:" + action.substring(action.indexOf(':') + 1) : action;
        return new Cell(label, action, assign, x, y, WIDTH[ring], HEIGHT[ring], chosen, ring, hover, icon, badge);
    }

    // Only the built-in groups have words of their own; a mod's or pack's group is shown as it wrote it.
    private String groupName(String category, String group) {
        Text own = category.equalsIgnoreCase("helixcore") ? AbilitiesBuiltIns.GROUP_NAMES.get(group) : null;
        return own == null ? group : Refusals.said(player, own);
    }
}
