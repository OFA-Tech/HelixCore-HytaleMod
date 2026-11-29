package net.ofatech.helixcore.domain.model.genetics;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.ports.PlayerFacts;

/**
 * Switches a gene by itself while something is true about the character, without touching their DNA or their
 * saved expression: a wolf gene active at night, a sun sickness active in sunlight. Checked once a second.
 *
 * @param geneId the gene to switch, for the characters who carry it
 * @param state the gene's state while the condition holds; when it stops holding the gene is as it was
 * @param condition what must be true
 */
public record GeneTrigger(String geneId, Expression state, Condition condition) {

    /** Something that is true or not about a player right now. */
    @FunctionalInterface
    public interface Condition {

        boolean holds(PlayerId player, PlayerFacts facts);

        static Condition inSunlight() {
            return (player, facts) -> facts.inSunlight(player);
        }

        static Condition atNight() {
            return (player, facts) -> facts.night(player);
        }

        /**
         * @param fraction a part of maximum health, from 0 to 1
         * @return true while the player's health is below it
         */
        static Condition healthBelow(double fraction) {
            return (player, facts) -> facts.healthFraction(player) < fraction;
        }

        /**
         * @param zones ids of world-generation zones; one area of the map can have several ids
         * @return true while the player stands in one of them
         */
        static Condition inZone(int... zones) {
            int[] ids = zones.clone();
            return (player, facts) -> {
                int zone = facts.zone(player);
                return zone >= 0 && java.util.Arrays.stream(ids).anyMatch(id -> id == zone);
            };
        }

        /** Holds while the game's own moon is in one of these phases, as the game numbers them. */
        static Condition moonPhase(int... phases) {
            int[] wanted = phases.clone();
            return (player, facts) -> {
                int phase = facts.moonPhase(player);
                return java.util.Arrays.stream(wanted).anyMatch(one -> one == phase);
            };
        }

        default Condition and(Condition other) {
            return (player, facts) -> holds(player, facts) && other.holds(player, facts);
        }

        default Condition not() {
            return (player, facts) -> !holds(player, facts);
        }
    }

    public GeneTrigger {
        Guard.notBlank(geneId, "geneId");
        Guard.notNull(state, "state");
        Guard.notNull(condition, "condition");
    }
}
