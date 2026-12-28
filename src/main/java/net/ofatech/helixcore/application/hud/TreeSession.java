package net.ofatech.helixcore.application.hud;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.genetics.Heritage;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.model.progress.SkillTree;

/**
 * One player's open skill tree: a map of nodes with the lines between them, a window onto it that can be moved
 * (so a tree can be as large as it likes), and the chosen node in words. It draws nothing; the platform draws
 * what it returns and sends back what was clicked.
 */
public final class TreeSession {

    /** How many columns and rows of the map the window shows at once. */
    public static final int COLUMNS = 5;

    public static final int ROWS = 4;

    /** The size of one place on the map, and of the node drawn in it, in pixels. */
    public static final int CELL = 150;

    public static final int NODE = 102;

    /** How thick a line between two nodes is. */
    public static final int LINE = 6;

    /** How many lines of facts the panel has room for. */
    public static final int FACTS = 6;

    private static final int WIDTH = COLUMNS * CELL;
    private static final int HEIGHT = ROWS * CELL;

    /** What a node is to the player right now. It is drawn as a shape and a mark, never as a colour alone. */
    public enum Mark {
        /** Every rank is bought. */
        BOUGHT,
        /** Some ranks are bought and another can be. */
        PARTLY,
        /** Its next rank can be bought now. */
        OPEN,
        /** Something is missing: a node, a requirement, points, or the other side of a fork was taken. */
        LOCKED
    }

    /**
     * A node in the window.
     *
     * @param id its id
     * @param name its name
     * @param icon its picture, as {@code Ability.icon()} gives it; may be empty
     * @param x the left edge of its place in the window
     * @param y the top edge of its place in the window
     * @param mark what it is to the player
     * @param badge the short text on it: its ranks as {@code 2/3}, or its cost
     * @param chosen whether it is the node the panel describes
     */
    public record Node(String id, String name, String icon, int x, int y, Mark mark, String badge, boolean chosen) {}

    /**
     * A straight piece of a line between two nodes, already cut to the window.
     *
     * @param x its left edge
     * @param y its top edge
     * @param width its width
     * @param height its height
     * @param lit whether both its nodes are bought
     */
    public record Line(int x, int y, int width, int height, boolean lit) {}

    /**
     * The chosen node in words.
     *
     * @param title its name; empty when no node is chosen
     * @param description what it does
     * @param facts its cost, ranks and everything it needs, each with whether the player has it
     * @param button the label of the button that buys it; empty when it cannot be bought now
     */
    public record Detail(String title, String description, List<String> facts, String button) {}

    /**
     * What to draw.
     *
     * @param title the tree's name
     * @param points the player's skill points
     * @param progress the ranks bought out of all there are, as {@code 15 / 114}
     * @param lines the lines, to draw first
     * @param nodes the nodes, to draw over them
     * @param detail the chosen node
     * @param notice the answer to the last click; may be empty
     * @param left whether there is more of the map that way
     * @param right whether there is more of the map that way
     * @param up whether there is more of the map that way
     * @param down whether there is more of the map that way
     */
    public record View(
            String title,
            int points,
            String progress,
            List<Line> lines,
            List<Node> nodes,
            Detail detail,
            String notice,
            boolean left,
            boolean right,
            boolean up,
            boolean down) {}

    private record Place(int column, int row) {}

    private final PlayerId player;
    private final SkillTree tree;
    private final ProgressService progress;
    private final Map<String, Place> places;
    private final int columns;
    private final int rows;
    private int panColumn;
    private int panRow;
    private String chosen = "";
    private String notice = "";

    /**
     * @param player whose tree this is
     * @param tree the tree
     * @param progress buys nodes, and knows what is bought and who the player is
     */
    public TreeSession(PlayerId player, SkillTree tree, ProgressService progress) {
        this.player = player;
        this.tree = tree;
        this.progress = progress;
        this.places = place(tree);
        this.columns = places.values().stream().mapToInt(Place::column).max().orElse(0) + 1;
        this.rows = places.values().stream().mapToInt(Place::row).max().orElse(0) + 1;
    }

    public View view() {
        return draw();
    }

    /**
     * Handles a click.
     *
     * @param action {@code node|<id>} to choose a node, {@code buy} to buy the chosen one, or
     *     {@code pan|<columns>|<rows>} to move the window
     */
    public View act(String action) {
        String[] parts = action.split("\\|");
        if (parts[0].equals("node")) {
            chosen = parts[1];
            notice = "";
        } else if (parts[0].equals("pan")) {
            panColumn = clamp(panColumn + Integer.parseInt(parts[1]), columns - COLUMNS);
            panRow = clamp(panRow + Integer.parseInt(parts[2]), rows - ROWS);
        } else if (parts[0].equals("buy") && !chosen.isEmpty()) {
            Result<SkillTree.State> bought = progress.buy(player, tree.id(), chosen);
            notice = bought.isSuccess()
                    ? Refusals.said(
                            player,
                            Text.key("helixcore.tree.bought_done", "Bought {name}.")
                                    .with(
                                            "name",
                                            tree.node(chosen)
                                                    .map(SkillTree.Node::name)
                                                    .orElse(chosen)))
                    : Refusals.said(player, bought.error());
        }
        return draw();
    }

    private static int clamp(int value, int most) {
        return Math.max(0, Math.min(Math.max(0, most), value));
    }

    private View draw() {
        progress.settle(player);
        SkillTree.State state = progress.skills(player);
        Requirement.Facts who = progress.facts(player);
        int bought = 0;
        int all = 0;
        List<Node> nodes = new ArrayList<>();
        List<Line> lines = new ArrayList<>();
        for (SkillTree.Node node : tree.nodes()) {
            if (!tree.shown(state, node) || !Heritage.listed(tree, state, node, who)) {
                // A hidden node, its lines and its ranks do not exist for the player until it is revealed.
                continue;
            }
            int rank = tree.rank(state, node.id());
            bought += rank;
            all += node.ranks();
            Place place = places.get(node.id());
            int x = (place.column() - panColumn) * CELL;
            int y = (place.row() - panRow) * CELL;
            for (String required : node.requires()) {
                if (!tree.node(required)
                        .map(before -> tree.shown(state, before))
                        .orElse(false)) {
                    continue;
                }
                Place from = places.get(required);
                boolean lit = rank > 0 && tree.rank(state, required) > 0;
                int fromX = (from.column() - panColumn) * CELL + CELL / 2;
                int fromY = (from.row() - panRow) * CELL + NODE / 2;
                int toX = x + CELL / 2;
                int toY = y + NODE / 2;
                // Along the row of the node it comes from, then down or up to this one.
                line(lines, Math.min(fromX, toX), fromY - LINE / 2, Math.abs(toX - fromX) + LINE / 2, LINE, lit);
                line(lines, toX - LINE / 2, Math.min(fromY, toY), LINE, Math.abs(toY - fromY), lit);
            }
            if (x >= 0 && x < WIDTH && y >= 0 && y < HEIGHT) {
                boolean open = tree.buy(node.id(), state, who).isSuccess();
                Mark mark =
                        rank >= node.ranks() ? Mark.BOUGHT : open ? rank > 0 ? Mark.PARTLY : Mark.OPEN : Mark.LOCKED;
                String badge =
                        node.ranks() > 1 ? rank + "/" + node.ranks() : rank > 0 ? "" : String.valueOf(node.cost());
                nodes.add(new Node(
                        node.id(),
                        node.name(),
                        node.icon(),
                        x,
                        y,
                        mark,
                        badge,
                        node.id().equals(chosen)));
            }
        }
        return new View(
                Heritage.words(player, tree.name()),
                state.points(),
                bought + " / " + all,
                lines,
                nodes,
                detail(state, who),
                notice,
                panColumn > 0,
                panColumn < columns - COLUMNS,
                panRow > 0,
                panRow < rows - ROWS);
    }

    // Adds the part of a line that is inside the window, if any.
    private static void line(List<Line> lines, int x, int y, int width, int height, boolean lit) {
        int left = Math.max(0, x);
        int top = Math.max(0, y);
        int right = Math.min(WIDTH, x + width);
        int bottom = Math.min(HEIGHT, y + height);
        if (right > left && bottom > top) {
            lines.add(new Line(left, top, right - left, bottom - top, lit));
        }
    }

    private Detail detail(SkillTree.State state, Requirement.Facts who) {
        Optional<SkillTree.Node> found =
                tree.node(chosen).filter(node -> tree.shown(state, node) && Heritage.listed(tree, state, node, who));
        if (found.isEmpty()) {
            return new Detail(
                    "",
                    Refusals.said(player, Text.key("helixcore.tree.click", "Click a node to read about it.")),
                    List.of(),
                    "");
        }
        SkillTree.Node node = found.get();
        int rank = tree.rank(state, node.id());
        List<String> lines = new ArrayList<>();
        lines.add(
                node.ranks() > 1
                        ? Refusals.said(
                                player,
                                Text.key("helixcore.tree.rank", "Rank {rank} of {most}")
                                        .with("rank", rank, "most", node.ranks()))
                        : rank > 0
                                ? Refusals.said(player, Text.key("helixcore.tree.is_bought", "Bought"))
                                : Refusals.said(player, Text.key("helixcore.tree.not_bought", "Not bought")));
        lines.addAll(node.stats());
        if (rank < node.ranks()) {
            lines.add(Refusals.said(
                    player,
                    Text.key("helixcore.tree.costs", "Costs {cost} skill point(s); you have {points}")
                            .with("cost", node.cost(), "points", state.points())));
            node.price()
                    .ifPresent(price -> lines.add(
                            who.energy(price.resource()) >= price.amount()
                                    ? Refusals.said(
                                            player,
                                            Text.key("helixcore.tree.have", "Have: {what}")
                                                    .with("what", (long) price.amount() + " " + price.resource()))
                                    : Refusals.said(
                                            player,
                                            Text.key("helixcore.tree.missing", "Missing: {what}")
                                                    .with("what", (long) price.amount() + " " + price.resource()))));
        }
        for (String required : node.requires()) {
            String name = tree.node(required).map(SkillTree.Node::name).orElse(required);
            lines.add(
                    tree.rank(state, required) > 0
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.tree.have", "Have: {what}")
                                            .with("what", name))
                            : Refusals.said(
                                    player,
                                    Text.key("helixcore.tree.missing", "Missing: {what}")
                                            .with("what", name)));
        }
        for (Requirement need : node.needs()) {
            lines.add(
                    need.unmet(who).isEmpty()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.tree.met", "Met: {what}")
                                            .with("what", Refusals.said(player, need.words())))
                            : Refusals.said(
                                    player,
                                    Text.key("helixcore.tree.not_met", "Not met: {what}")
                                            .with("what", Refusals.said(player, need.words()))));
        }
        tree.excludedBy(node.id(), state)
                .ifPresentOrElse(
                        fork -> lines.add(Refusals.said(
                                player,
                                Text.key("helixcore.tree.shut_by", "Shut out by {name}")
                                        .with("name", fork.name()))),
                        () -> node.excludes().stream()
                                .sorted()
                                .forEach(other -> lines.add(Refusals.said(
                                        player,
                                        Text.key("helixcore.tree.shuts", "Shuts out {name}")
                                                .with(
                                                        "name",
                                                        tree.node(other)
                                                                .map(SkillTree.Node::name)
                                                                .orElse(other))))));
        boolean open = tree.buy(node.id(), state, who).isSuccess();
        return new Detail(
                node.name(),
                Heritage.words(player, node.description()),
                lines.subList(0, Math.min(FACTS, lines.size())),
                !open
                        ? ""
                        : rank > 0
                                ? Refusals.said(player, Text.key("helixcore.tree.upgrade", "Upgrade"))
                                : Refusals.said(player, Text.key("helixcore.tree.buy", "Buy")));
    }

    /**
     * Where each node goes: where its author put it, or else one column after the last node it requires, in the
     * first free row of that column.
     */
    private static Map<String, Place> place(SkillTree tree) {
        Map<String, Place> places = new HashMap<>();
        Map<String, Integer> depths = new HashMap<>();
        for (SkillTree.Node node : tree.nodes()) {
            if (node.x() >= 0 && node.y() >= 0) {
                places.put(node.id(), new Place(node.x(), node.y()));
            }
        }
        for (SkillTree.Node node : tree.nodes()) {
            if (!places.containsKey(node.id())) {
                int column = depth(tree, node, depths, 0);
                int row = 0;
                while (places.containsValue(new Place(column, row))) {
                    row++;
                }
                places.put(node.id(), new Place(column, row));
            }
        }
        return places;
    }

    private static int depth(SkillTree tree, SkillTree.Node node, Map<String, Integer> known, int guard) {
        Integer done = known.get(node.id());
        if (done != null) {
            return done;
        }
        int depth = 0;
        // A tree whose nodes require each other in a ring has no depth; the guard stops the walk.
        if (guard <= tree.nodes().size()) {
            for (String required : node.requires()) {
                SkillTree.Node before = tree.node(required).orElseThrow();
                depth = Math.max(depth, (before.x() >= 0 ? before.x() : depth(tree, before, known, guard + 1)) + 1);
            }
        }
        known.put(node.id(), depth);
        return depth;
    }
}
