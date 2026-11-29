package net.ofatech.helixcore.domain.model.progress;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * A tree of things a player buys with skill points.
 *
 * @param id unique id, for example {@code mymod:vampire}
 * @param name the name players see
 * @param nodes the nodes; ids are unique within the tree
 */
public record SkillTree(String id, String name, List<Node> nodes) {

    /**
     * One thing to buy.
     *
     * @param id the node's id within its tree
     * @param name the name players see
     * @param cost skill points it costs; zero or more
     * @param requires nodes of the same tree that must be bought first
     * @param gives what the player has from then on
     */
    public record Node(String id, String name, int cost, Set<String> requires, List<Contribution> gives) {

        public Node {
            Guard.notBlank(id, "id");
            Guard.notBlank(name, "name");
            requires = Set.copyOf(Guard.notNull(requires, "requires"));
            gives = List.copyOf(Guard.notNull(gives, "gives"));
            if (cost < 0) {
                throw new DomainException("Node " + id + " cannot cost less than nothing");
            }
        }
    }

    /**
     * What is saved about one player's skills.
     *
     * @param points skill points the player can spend
     * @param bought the bought nodes, each as {@code treeId/nodeId}
     */
    public record State(int points, Set<String> bought) {

        public static final State EMPTY = new State(0, Set.of());

        public State {
            bought = bought == null ? Set.of() : Set.copyOf(bought);
        }

        public State withPoints(int more) {
            return new State(points + more, bought);
        }
    }

    public SkillTree {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        nodes = List.copyOf(Guard.notNull(nodes, "nodes"));
        Set<String> ids = new HashSet<>();
        for (Node node : nodes) {
            if (!ids.add(node.id())) {
                throw new DomainException("Tree " + id + " has two nodes called " + node.id());
            }
        }
        for (Node node : nodes) {
            if (!ids.containsAll(node.requires())) {
                throw new DomainException(
                        "Node " + node.id() + " of tree " + id + " requires a node that is not there");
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
     * Buys a node. Pure: it reads no store. Bought nodes are never taken back.
     *
     * @param nodeId the node to buy
     * @param state the player's skills
     * @return the player's skills after buying, or {@code Skills.UnknownNode}, {@code Skills.AlreadyBought},
     *     {@code Skills.MissingRequirement} or {@code Skills.NotEnoughPoints}
     */
    public Result<State> buy(String nodeId, State state) {
        Optional<Node> found = node(nodeId);
        if (found.isEmpty()) {
            return Result.failure(Error.notFound("Skills.UnknownNode", "Tree " + id + " has no node " + nodeId + "."));
        }
        Node node = found.get();
        if (state.bought().contains(key(id, node.id()))) {
            return Result.failure(Error.conflict("Skills.AlreadyBought", "You already have " + node.name() + "."));
        }
        for (String required : node.requires()) {
            if (!state.bought().contains(key(id, required))) {
                String name = node(required).map(Node::name).orElse(required);
                return Result.failure(
                        Error.conflict("Skills.MissingRequirement", node.name() + " needs " + name + " first."));
            }
        }
        if (state.points() < node.cost()) {
            return Result.failure(Error.conflict(
                    "Skills.NotEnoughPoints",
                    node.name() + " costs " + node.cost() + " skill points; you have " + state.points() + "."));
        }
        Set<String> bought = new HashSet<>(state.bought());
        bought.add(key(id, node.id()));
        return Result.success(new State(state.points() - node.cost(), bought));
    }
}
