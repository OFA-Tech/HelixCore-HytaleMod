package net.ofatech.helixcore.domain.model.progress;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.kind.Values;

/**
 * Something a player must be, beyond owning other nodes, before a node of a skill tree can be bought: a level, a
 * karma, a class, a trait, a mastery. A node can carry several; all must hold.
 */
public sealed interface Requirement {

    /** What a requirement asks about the player who wants to buy. */
    interface Facts {

        /** A player nothing is known about: level 0, every value zero, nothing chosen. */
        Facts NONE = new Facts() {
            @Override
            public int level() {
                return 0;
            }

            @Override
            public double standing(String standingId) {
                return 0;
            }

            @Override
            public double trait(String traitId) {
                return 0;
            }

            @Override
            public boolean chosen(String choiceId) {
                return false;
            }

            @Override
            public double mastery(String abilityId) {
                return 0;
            }

            @Override
            public double energy(String energyId) {
                return 0;
            }

            @Override
            public boolean owns(String treeId, String nodeId) {
                return false;
            }
        };

        int level();

        double standing(String standingId);

        double trait(String traitId);

        boolean chosen(String choiceId);

        double mastery(String abilityId);

        /** How much of an energy the player has, for nodes with a price. */
        double energy(String energyId);

        /** Whether the player has bought a node of any tree. */
        boolean owns(String treeId, String nodeId);

        /**
         * @return one of the player's ages in days; zero where nobody knows
         */
        default long age(String agingId) {
            return 0;
        }

        /**
         * @return whether a flag of the whole server is set; false where nobody knows
         */
        default boolean flag(String name) {
            return false;
        }

        /**
         * @return whether a condition of powers holds for the player now; empty where nobody can tell
         */
        default Optional<Boolean> holds(GeneTrigger.Condition condition) {
            return Optional.empty();
        }

        /**
         * @return what the player is told about a requirement of an addon; empty if it is met
         */
        default Optional<String> unmet(Custom need) {
            return Optional.of(need.text());
        }
    }

    /**
     * Any condition powers can use, such as night or a place. One nobody can answer is not met.
     *
     * @param condition the condition
     * @param label what players read, such as {@code night}
     */
    record When(GeneTrigger.Condition condition, String label) implements Requirement {

        public When {
            Guard.notNull(condition, "condition");
            Guard.notBlank(label, "label");
        }

        @Override
        public Optional<String> unmet(Facts facts) {
            return facts.holds(condition).orElse(false) ? Optional.empty() : Optional.of(text());
        }

        @Override
        public Text words() {
            return Text.key("helixcore.requirement.requires", "Requires {what}").with("what", label);
        }
    }

    /**
     * @param facts the player
     * @return empty if the requirement holds; otherwise what the player is told, such as "Requires Evil Karma"
     */
    Optional<String> unmet(Facts facts);

    /**
     * @return the requirement in words, shown whether or not it holds
     */
    default String text() {
        return words().fallbackText();
    }

    /**
     * @return {@link #text} with its language key
     */
    Text words();

    /**
     * @param unmet what {@link #unmet} answered
     * @return the same with a language key when it is the requirement's own words, else as it was written
     */
    default Text why(String unmet) {
        return unmet.equals(text()) ? words() : Text.of(unmet);
    }

    /**
     * A requirement of an addon, registered with {@code api.kinds()}.
     *
     * @param kind its id, such as {@code mymod:bloodline-age}
     * @param values what the pack or the code wrote for it
     * @param label what players read, such as {@code an elder}
     */
    record Custom(String kind, Values values, String label) implements Requirement {

        public Custom {
            Values.kindId(kind);
            Guard.notBlank(label, "label");
        }

        @Override
        public Optional<String> unmet(Facts facts) {
            return facts.unmet(this);
        }

        @Override
        public Text words() {
            return Text.key("helixcore.requirement.requires", "Requires {what}").with("what", label);
        }
    }

    /** At least a level. */
    record Level(int min) implements Requirement {

        @Override
        public Optional<String> unmet(Facts facts) {
            return facts.level() >= min ? Optional.empty() : Optional.of(text());
        }

        @Override
        public Text words() {
            return Text.key("helixcore.requirement.level", "Requires level {level}")
                    .with("level", min);
        }
    }

    /**
     * A standing, such as karma, within a range: the two ends make "good only" and "evil only" branches.
     *
     * @param standingId the standing
     * @param min the least it may be
     * @param max the most it may be
     * @param label the range in words, such as {@code Evil Karma}
     */
    record InStanding(String standingId, double min, double max, String label) implements Requirement {

        public InStanding {
            Guard.notBlank(standingId, "standingId");
            Guard.notBlank(label, "label");
        }

        @Override
        public Optional<String> unmet(Facts facts) {
            double value = facts.standing(standingId);
            return value >= min && value <= max ? Optional.empty() : Optional.of(text());
        }

        @Override
        public Text words() {
            return Text.key("helixcore.requirement.requires", "Requires {what}").with("what", label);
        }
    }

    /** A trait at or above a value, in words such as {@code Night Vision}. */
    record HasTrait(String traitId, double min, String label) implements Requirement {

        public HasTrait {
            Guard.notBlank(traitId, "traitId");
            Guard.notBlank(label, "label");
        }

        @Override
        public Optional<String> unmet(Facts facts) {
            return facts.trait(traitId) >= min ? Optional.empty() : Optional.of(text());
        }

        @Override
        public Text words() {
            return Text.key("helixcore.requirement.requires", "Requires {what}").with("what", label);
        }
    }

    /** A class, title or other choice being the active one, in words such as {@code the Fighter class}. */
    record Chosen(String choiceId, String label) implements Requirement {

        public Chosen {
            Guard.notBlank(choiceId, "choiceId");
            Guard.notBlank(label, "label");
        }

        @Override
        public Optional<String> unmet(Facts facts) {
            return facts.chosen(choiceId) ? Optional.empty() : Optional.of(text());
        }

        @Override
        public Text words() {
            return Text.key("helixcore.requirement.requires", "Requires {what}").with("what", label);
        }
    }

    /** A node of another tree being bought, in words such as {@code Fangs from Blood Arts}. */
    record OwnsNode(String treeId, String nodeId, String label) implements Requirement {

        public OwnsNode {
            Guard.notBlank(treeId, "treeId");
            Guard.notBlank(nodeId, "nodeId");
            Guard.notBlank(label, "label");
        }

        @Override
        public Optional<String> unmet(Facts facts) {
            return facts.owns(treeId, nodeId) ? Optional.empty() : Optional.of(text());
        }

        @Override
        public Text words() {
            return Text.key("helixcore.requirement.requires", "Requires {what}").with("what", label);
        }
    }

    /** Mastery of an ability at or above a value, in words such as {@code Bite mastery 50}. */
    record Mastery(String abilityId, double min, String label) implements Requirement {

        public Mastery {
            Guard.notBlank(abilityId, "abilityId");
            Guard.notBlank(label, "label");
        }

        @Override
        public Optional<String> unmet(Facts facts) {
            return facts.mastery(abilityId) >= min ? Optional.empty() : Optional.of(text());
        }

        @Override
        public Text words() {
            return Text.key("helixcore.requirement.requires", "Requires {what}").with("what", label);
        }
    }

    /**
     * Needs a flag of the whole server to be set: a floor cleared by anyone opens it to everyone.
     *
     * @param name the flag
     * @param label what players read, such as {@code Floor 1 cleared}
     */
    record WorldFlag(String name, String label) implements Requirement {

        public WorldFlag {
            Guard.notBlank(name, "name");
            Guard.notBlank(label, "label");
        }

        @Override
        public Optional<String> unmet(Facts facts) {
            return facts.flag(name) ? Optional.empty() : Optional.of(text());
        }

        @Override
        public Text words() {
            return Text.key("helixcore.requirement.requires", "Requires {what}").with("what", label);
        }
    }

    /**
     * Needs one of the player's ages to have reached a number of days: an elder vampire, an old bond.
     *
     * @param agingId the age
     * @param days how old it must be
     * @param label what players read, such as {@code a hundred days a vampire}
     */
    record Aged(String agingId, long days, String label) implements Requirement {

        public Aged {
            Guard.notBlank(agingId, "agingId");
            Guard.notBlank(label, "label");
        }

        @Override
        public Optional<String> unmet(Facts facts) {
            return facts.age(agingId) >= days ? Optional.empty() : Optional.of(text());
        }

        @Override
        public Text words() {
            return Text.key("helixcore.requirement.requires", "Requires {what}").with("what", label);
        }
    }
}
