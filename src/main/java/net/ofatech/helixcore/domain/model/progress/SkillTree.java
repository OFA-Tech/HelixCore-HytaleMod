package net.ofatech.helixcore.domain.model.progress;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * A tree of things a player buys with skill points. A tree can be general, or belong to one ability and hold that
 * ability's upgrades, so every ability can have a tree of its own as large as it needs.
 *
 * @param id unique id, for example {@code mymod:vampire}
 * @param name the name players see
 * @param nodes the nodes; ids are unique within the tree
 * @param ability the id of the ability this tree upgrades; empty for a general tree
 */
public record SkillTree(String id, String name, List<Node> nodes, String ability) {

    /**
     * One thing to buy. Start from {@link #Node(String, String, int, Set, List)} and add the rest with the
     * {@code with...} methods.
     *
     * @param id the node's id within its tree
     * @param name the name players see
     * @param cost skill points one rank costs; zero or more
     * @param requires nodes of the same tree that must be bought first
     * @param gives what the player has from then on, once for every rank bought
     * @param description what it does, in a sentence or two; may be empty
     * @param icon its picture, as {@code Ability.icon()} describes; may be empty
     * @param x its column on the tree's map, from 0; -1 to be placed after the nodes it requires
     * @param y its row on the tree's map, from 0; -1 to be placed
     * @param ranks how many times it can be bought; 1 or more
     * @param excludes nodes of the same tree that can no longer be bought once this one is, and the other way
     *     round: the two sides of a fork
     * @param needs what the player must be, beyond owning nodes, such as a level or a karma
     * @param price an energy one rank costs on top of the skill points, such as a currency; may be absent
     * @param auto whether the node buys itself as soon as it can be bought: a gate that marks a point reached
     * @param hidden whether the node is not shown, and cannot be bought, until it is revealed to the player
     * @param stats short facts shown with it, such as {@code Damage 8} or {@code Range 12 blocks}
     */
    public record Node(
            String id,
            String name,
            int cost,
            Set<String> requires,
            List<Contribution> gives,
            String description,
            String icon,
            int x,
            int y,
            int ranks,
            Set<String> excludes,
            List<Requirement> needs,
            Optional<Cost> price,
            boolean auto,
            boolean hidden,
            List<String> stats) {

        /** A node bought once, placed by the tree, with no fork and no further requirement. */
        public Node(String id, String name, int cost, Set<String> requires, List<Contribution> gives) {
            this(
                    id,
                    name,
                    cost,
                    requires,
                    gives,
                    "",
                    "",
                    -1,
                    -1,
                    1,
                    Set.of(),
                    List.of(),
                    Optional.empty(),
                    false,
                    false,
                    List.of());
        }

        public Node {
            Guard.notBlank(id, "id");
            Guard.notBlank(name, "name");
            Guard.notNull(description, "description");
            Guard.notNull(icon, "icon");
            Guard.notNull(price, "price");
            requires = Set.copyOf(Guard.notNull(requires, "requires"));
            gives = List.copyOf(Guard.notNull(gives, "gives"));
            excludes = Set.copyOf(Guard.notNull(excludes, "excludes"));
            needs = List.copyOf(Guard.notNull(needs, "needs"));
            stats = List.copyOf(Guard.notNull(stats, "stats"));
            if (cost < 0) {
                throw new DomainException("Node " + id + " cannot cost less than nothing");
            }
            if (ranks < 1) {
                throw new DomainException("Node " + id + " needs at least one rank");
            }
        }

        public Node withDescription(String text) {
            return new Node(
                    id, name, cost, requires, gives, text, icon, x, y, ranks, excludes, needs, price, auto, hidden,
                    stats);
        }

        public Node withIcon(String picture) {
            return new Node(
                    id,
                    name,
                    cost,
                    requires,
                    gives,
                    description,
                    picture,
                    x,
                    y,
                    ranks,
                    excludes,
                    needs,
                    price,
                    auto,
                    hidden,
                    stats);
        }

        /** Places the node on the tree's map: a column and a row, each from 0. */
        public Node at(int column, int row) {
            return new Node(
                    id,
                    name,
                    cost,
                    requires,
                    gives,
                    description,
                    icon,
                    column,
                    row,
                    ranks,
                    excludes,
                    needs,
                    price,
                    auto,
                    hidden,
                    stats);
        }

        public Node withRanks(int times) {
            return new Node(
                    id,
                    name,
                    cost,
                    requires,
                    gives,
                    description,
                    icon,
                    x,
                    y,
                    times,
                    excludes,
                    needs,
                    price,
                    auto,
                    hidden,
                    stats);
        }

        public Node withExcludes(Set<String> nodeIds) {
            return new Node(
                    id,
                    name,
                    cost,
                    requires,
                    gives,
                    description,
                    icon,
                    x,
                    y,
                    ranks,
                    nodeIds,
                    needs,
                    price,
                    auto,
                    hidden,
                    stats);
        }

        public Node withNeeds(List<Requirement> requirements) {
            return new Node(
                    id,
                    name,
                    cost,
                    requires,
                    gives,
                    description,
                    icon,
                    x,
                    y,
                    ranks,
                    excludes,
                    requirements,
                    price,
                    auto,
                    hidden,
                    stats);
        }

        /** Makes one rank also cost an energy, such as a currency. */
        public Node withPrice(Cost energy) {
            return new Node(
                    id,
                    name,
                    cost,
                    requires,
                    gives,
                    description,
                    icon,
                    x,
                    y,
                    ranks,
                    excludes,
                    needs,
                    Optional.of(energy),
                    auto,
                    hidden,
                    stats);
        }

        /** Makes the node buy itself as soon as it can be bought. */
        public Node asGate() {
            return new Node(
                    id,
                    name,
                    cost,
                    requires,
                    gives,
                    description,
                    icon,
                    x,
                    y,
                    ranks,
                    excludes,
                    needs,
                    price,
                    true,
                    hidden,
                    stats);
        }

        /** Hides the node until it is revealed to the player. */
        public Node asHidden() {
            return new Node(
                    id,
                    name,
                    cost,
                    requires,
                    gives,
                    description,
                    icon,
                    x,
                    y,
                    ranks,
                    excludes,
                    needs,
                    price,
                    auto,
                    true,
                    stats);
        }

        public Node withStats(List<String> facts) {
            return new Node(
                    id,
                    name,
                    cost,
                    requires,
                    gives,
                    description,
                    icon,
                    x,
                    y,
                    ranks,
                    excludes,
                    needs,
                    price,
                    auto,
                    hidden,
                    facts);
        }
    }

    /**
     * What is saved about one player's skills.
     *
     * @param points skill points the player can spend
     * @param bought the bought nodes, each as {@code treeId/nodeId}; a further rank n as {@code treeId/nodeId#n}
     * @param revealed the hidden nodes shown to the player, each as {@code treeId/nodeId}
     */
    public record State(int points, Set<String> bought, Set<String> revealed) {

        public static final State EMPTY = new State(0, Set.of(), Set.of());

        /** Skills with no hidden node revealed. */
        public State(int points, Set<String> bought) {
            this(points, bought, Set.of());
        }

        public State {
            bought = bought == null ? Set.of() : Set.copyOf(bought);
            revealed = revealed == null ? Set.of() : Set.copyOf(revealed);
        }

        public State withPoints(int more) {
            return new State(points + more, bought, revealed);
        }

        public State withRevealed(String key) {
            Set<String> next = new HashSet<>(revealed);
            next.add(key);
            return new State(points, bought, next);
        }
    }

    /** A general tree, upgrading no ability in particular. */
    public SkillTree(String id, String name, List<Node> nodes) {
        this(id, name, nodes, "");
    }

    public SkillTree {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notNull(ability, "ability");
        nodes = List.copyOf(Guard.notNull(nodes, "nodes"));
        Set<String> ids = new HashSet<>();
        for (Node node : nodes) {
            if (!ids.add(node.id())) {
                throw new DomainException("Tree " + id + " has two nodes called " + node.id());
            }
        }
        for (Node node : nodes) {
            if (!ids.containsAll(node.requires()) || !ids.containsAll(node.excludes())) {
                throw new DomainException("Node " + node.id() + " of tree " + id + " names a node that is not there");
            }
        }
    }

    public Optional<Node> node(String nodeId) {
        return nodes.stream().filter(node -> node.id().equals(nodeId)).findFirst();
    }

    public static String key(String treeId, String nodeId) {
        return treeId + "/" + nodeId;
    }

    /**
     * @param state a player's skills
     * @param nodeId a node of this tree
     * @return how many ranks of it the player has bought
     */
    public int rank(State state, String nodeId) {
        String key = key(id, nodeId);
        if (!state.bought().contains(key)) {
            return 0;
        }
        int rank = 1;
        while (state.bought().contains(key + "#" + (rank + 1))) {
            rank++;
        }
        return rank;
    }

    /**
     * @param state a player's skills
     * @param node a node of this tree
     * @return whether the player may see it: it is not hidden, or was revealed, or is already theirs
     */
    public boolean shown(State state, Node node) {
        return !node.hidden() || state.revealed().contains(key(id, node.id())) || rank(state, node.id()) > 0;
    }

    /**
     * @param nodeId a node of this tree
     * @param state a player's skills
     * @return the bought node that shuts this one out, on either side of a fork
     */
    public Optional<Node> excludedBy(String nodeId, State state) {
        Optional<Node> found = node(nodeId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        return nodes.stream()
                .filter(other -> rank(state, other.id()) > 0)
                .filter(other -> other.excludes().contains(nodeId)
                        || found.get().excludes().contains(other.id()))
                .findFirst();
    }

    /**
     * Takes back every node of this tree a player bought and returns the skill points they cost. Energy prices
     * are not returned, gates (nodes that buy themselves) stay bought, hidden nodes stay revealed, and other
     * trees are untouched.
     *
     * @return the player's skills afterwards
     */
    public State reset(State state) {
        int back = 0;
        Set<String> bought = new HashSet<>(state.bought());
        for (Node node : nodes) {
            if (node.auto()) {
                // A gate bought itself and would again at once; taking it back only to re-buy it charges twice.
                continue;
            }
            back += rank(state, node.id()) * node.cost();
            String key = key(id, node.id());
            bought.removeIf(owned -> owned.equals(key) || owned.startsWith(key + "#"));
        }
        return new State(state.points() + back, bought, state.revealed());
    }

    /** Buys a node for a player nothing is asked of; see {@link #buy(String, State, Requirement.Facts)}. */
    public Result<State> buy(String nodeId, State state) {
        return buy(nodeId, state, Requirement.Facts.NONE);
    }

    /**
     * Buys a node, or its next rank. Pure: it reads no store, and it takes the skill points but not the node's
     * energy price, which the caller spends. Bought nodes are never taken back.
     *
     * @param nodeId the node to buy
     * @param state the player's skills
     * @param facts the player, for what the node needs beyond other nodes
     * @return the player's skills after buying, or {@code Skills.UnknownNode} (also for a hidden node not yet
     *     revealed), {@code Skills.AlreadyBought}, {@code Skills.MissingRequirement}, {@code Skills.Excluded},
     *     {@code Skills.Requirement}, {@code Skills.NotEnoughPoints} or {@code Skills.NotEnoughEnergy}
     */
    public Result<State> buy(String nodeId, State state, Requirement.Facts facts) {
        return buy(nodeId, state, facts, false);
    }

    /** As {@link #buy}, for a node whose price was already taken. */
    public Result<State> bought(String nodeId, State state, Requirement.Facts facts) {
        return buy(nodeId, state, facts, true);
    }

    private Result<State> buy(String nodeId, State state, Requirement.Facts facts, boolean paid) {
        Optional<Node> found = node(nodeId).filter(node -> shown(state, node));
        if (found.isEmpty()) {
            return Result.failure(Error.notFound(
                    "Skills.UnknownNode",
                    Text.key("helixcore.refusal.skills_unknown_node", "Tree {tree} has no node {node}.")
                            .with("tree", id, "node", nodeId)));
        }
        Node node = found.get();
        int rank = rank(state, node.id());
        if (rank >= node.ranks()) {
            return Result.failure(Error.conflict(
                    "Skills.AlreadyBought",
                    Text.key("helixcore.refusal.skills_already_bought", "You already have {name}.")
                            .with("name", node.name())));
        }
        for (String required : node.requires()) {
            if (rank(state, required) == 0) {
                String name = node(required).map(Node::name).orElse(required);
                return Result.failure(Error.conflict(
                        "Skills.MissingRequirement",
                        Text.key("helixcore.refusal.skills_missing_requirement", "{name} needs {needed} first.")
                                .with("name", node.name(), "needed", name)));
            }
        }
        Optional<Node> fork = excludedBy(node.id(), state);
        if (fork.isPresent()) {
            return Result.failure(Error.conflict(
                    "Skills.Excluded",
                    Text.key("helixcore.refusal.skills_excluded", "{name} cannot be taken with {other}.")
                            .with("name", node.name(), "other", fork.get().name())));
        }
        for (Requirement need : node.needs()) {
            Optional<String> unmet = need.unmet(facts);
            if (unmet.isPresent()) {
                return Result.failure(Error.conflict(
                        "Skills.Requirement",
                        Text.key("helixcore.refusal.skills_requirement", "{name}: {why}.")
                                .with("name", node.name(), "why", unmet.get())));
            }
        }
        if (state.points() < node.cost()) {
            return Result.failure(Error.conflict(
                    "Skills.NotEnoughPoints",
                    Text.key(
                                    "helixcore.refusal.skills_not_enough_points",
                                    "{name} costs {cost} skill points; you have {have}.")
                            .with("name", node.name(), "cost", node.cost(), "have", state.points())));
        }
        if (!paid
                && node.price().isPresent()
                && facts.energy(node.price().get().resource())
                        < node.price().get().amount()) {
            Cost price = node.price().get();
            return Result.failure(Error.conflict(
                    "Skills.NotEnoughEnergy",
                    Text.key("helixcore.refusal.skills_not_enough_energy_other", "{name} costs {amount} {resource}.")
                            .with("name", node.name(), "amount", (long) price.amount(), "resource", price.resource())));
        }
        Set<String> bought = new HashSet<>(state.bought());
        bought.add(rank == 0 ? key(id, node.id()) : key(id, node.id()) + "#" + (rank + 1));
        return Result.success(new State(state.points() - node.cost(), bought, state.revealed()));
    }
}
