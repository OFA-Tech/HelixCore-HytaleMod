package net.ofatech.helixcore.domain.model.progress;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * How players level up: experience fills a bar, a full bar is a level, and each level pays points to spend on
 * attributes and on skill trees.
 *
 * @param maxLevel the highest level; experience past it is dropped
 * @param baseXp the experience from level 1 to level 2
 * @param growth each level needs this many times the experience of the one before; 1 keeps it flat
 * @param attributePoints the points to spend on attributes paid by each level
 * @param skillPoints the skill points paid by each level
 */
public record Leveling(int maxLevel, long baseXp, double growth, int attributePoints, int skillPoints) {

    /** Levels to 100, a hundred experience for the first, a tenth more for each next, 3 and 1 points a level. */
    public static final Leveling DEFAULT = new Leveling(100, 100, 1.1, 3, 1);

    /**
     * What is saved about one player's level.
     *
     * @param level their level, from 1
     * @param xp the experience gathered within that level
     * @param points attribute points not yet spent
     * @param attributes the points spent on each attribute, by attribute id
     */
    public record State(int level, long xp, int points, Map<String, Integer> attributes) {

        public static final State EMPTY = new State(1, 0, 0, Map.of());

        public State {
            // Gson leaves missing fields at zero or null.
            level = Math.max(1, level);
            attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        }
    }

    /**
     * What an admin set an attribute to give for one trait with every point in it.
     *
     * @param attributeId the attribute
     * @param traitId one of the traits it raises
     * @param bonus the bonus at the attribute's maximum
     */
    public record Maximum(String attributeId, String traitId, double bonus) {}

    /**
     * Something a player puts points in, such as strength or agility.
     *
     * @param id unique id, for example {@code mymod:strength}
     * @param name the name players see
     * @param max the most points a player can put in it
     * @param scales the traits it raises
     */
    public record Attribute(String id, String name, int max, List<Scaling> scales) {

        /**
         * One trait an attribute raises: the bonus is {@code base + perPoint * points}. Use a base of 1 for traits
         * that multiply, such as move speed, and 0 for traits that add.
         */
        public record Scaling(String traitId, double base, double perPoint) {}

        public Attribute {
            Guard.notBlank(id, "id");
            Guard.notBlank(name, "name");
            scales = List.copyOf(Guard.notNull(scales, "scales"));
            if (max < 1) {
                throw new DomainException("Attribute " + id + " needs a maximum of at least one point");
            }
        }

        /**
         * @param points the points a player put in
         * @return what they get for them; nothing for no points
         */
        public List<Contribution> gives(int points) {
            return gives(points, Map.of());
        }

        /**
         * @param points the points a player put in
         * @param atMaximum the bonus an admin set for a trait with every point in; other traits follow the pack
         * @return what they get for them
         */
        public List<Contribution> gives(int points, Map<String, Double> atMaximum) {
            List<Contribution> gives = new ArrayList<>();
            if (points > 0) {
                for (Scaling scale : scales) {
                    Double set = atMaximum.get(scale.traitId());
                    // A pack may lower its maximum under the points already spent: never more than the set value.
                    double bonus = set == null
                            ? scale.base() + scale.perPoint() * points
                            : scale.base() + (set - scale.base()) * Math.min(points, max) / max;
                    gives.add(new Contribution.TraitBonus(scale.traitId(), bonus));
                }
            }
            return gives;
        }
    }

    /**
     * A standing that follows from a player's level, such as hunter ranks E to S. A player holds the rank with the
     * highest level they have reached; nothing stores it.
     *
     * @param id unique id, for example {@code mymod:rank-s}
     * @param name the name players see
     * @param minLevel the level it starts at
     * @param gives what the player has while holding it
     */
    public record Rank(String id, String name, int minLevel, List<Contribution> gives) {

        public Rank {
            Guard.notBlank(id, "id");
            Guard.notBlank(name, "name");
            gives = List.copyOf(Guard.notNull(gives, "gives"));
        }
    }

    /**
     * Something a player has from a level on, on top of everything before it: a skill learned at level 55, a
     * second jump at 20. With a choice it only counts while that option is the player's choice in its group, as a
     * class's skills do.
     *
     * @param id unique id, for example {@code mymod:goliath-capture}
     * @param minLevel the level it starts at
     * @param choice the option the player must have chosen for it to count; empty for everyone
     * @param gives what the player has from then on
     */
    public record Milestone(String id, int minLevel, java.util.Optional<String> choice, List<Contribution> gives) {

        public Milestone {
            Guard.notBlank(id, "id");
            Guard.notNull(choice, "choice");
            gives = List.copyOf(Guard.notNull(gives, "gives"));
        }
    }

    public Leveling {
        if (maxLevel < 1 || baseXp < 1 || growth < 1 || attributePoints < 0 || skillPoints < 0) {
            throw new DomainException(
                    "Leveling needs a level and experience of at least one, a growth of at least 1 and no negative"
                            + " points");
        }
    }

    /**
     * @param level a level
     * @return the experience from that level to the next
     */
    public long xpToNext(int level) {
        return Math.max(1, Math.round(baseXp * Math.pow(growth, level - 1)));
    }

    /**
     * @param state a player's level
     * @param xp experience gained; zero or less changes nothing
     * @return their level afterwards, with the attribute points of every level gained
     */
    public State gain(State state, long xp) {
        int level = state.level();
        long have = state.xp() + Math.max(0, xp);
        while (level < maxLevel && have >= xpToNext(level)) {
            have -= xpToNext(level);
            level++;
        }
        if (level >= maxLevel) {
            have = 0;
        }
        return new State(level, have, state.points() + (level - state.level()) * attributePoints, state.attributes());
    }

    /**
     * Spends attribute points.
     *
     * @param state a player's level
     * @param attribute where to put the points
     * @param points how many
     * @return their level afterwards, or {@code Levels.NotEnoughPoints} or {@code Levels.AttributeFull}
     */
    public static Result<State> spend(State state, Attribute attribute, int points) {
        int spent = state.attributes().getOrDefault(attribute.id(), 0);
        if (points < 1 || points > state.points()) {
            return Result.failure(Error.conflict(
                    "Levels.NotEnoughPoints",
                    Text.key(
                                    "helixcore.refusal.levels_not_enough_points",
                                    "You have {have} attribute points; that needs {need}.")
                            .with("have", state.points(), "need", Math.max(1, points))));
        }
        if (spent + points > attribute.max()) {
            return Result.failure(Error.conflict(
                    "Levels.AttributeFull",
                    Text.key("helixcore.refusal.levels_attribute_full", "{name} cannot go above {max}.")
                            .with("name", attribute.name(), "max", attribute.max())));
        }
        Map<String, Integer> next = new HashMap<>(state.attributes());
        next.put(attribute.id(), spent + points);
        return Result.success(new State(state.level(), state.xp(), state.points() - points, next));
    }
}
