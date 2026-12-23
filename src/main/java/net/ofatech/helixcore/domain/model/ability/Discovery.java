package net.ofatech.helixcore.domain.model.ability;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * Abilities a character comes to know by fighting, instead of being given them: the spells of a grimoire that
 * write themselves in as it is used. It runs for a player while they have the trait named by its id above
 * zero, so a gene, a species or an item decides whose it is.
 *
 * <p>Each time the player uses an ability of the pool there is a chance they learn another of it that they do
 * not know yet. The chance is higher while their health is low and while they know few.
 *
 * @param id unique id, and the id of the trait that makes it run, such as {@code mymod:fire-grimoire}
 * @param name what players see
 * @param pool the abilities that can be learnt, and whose use can teach one
 * @param chance the chance at each use, from 0 to 1
 * @param desperate what the chance is multiplied by while the player is under a third of their health
 * @param novice what the chance is multiplied by while they know fewer than {@code noviceBelow} of the pool
 * @param noviceBelow how many of the pool a player knows before they are no novice
 */
public record Discovery(
        String id, String name, List<String> pool, double chance, double desperate, double novice, int noviceBelow) {

    /**
     * What is saved about one player's discoveries.
     *
     * @param learnt the ids of the abilities they have discovered
     */
    public record State(Set<String> learnt) {

        public static final State EMPTY = new State(Set.of());

        public State {
            // Gson leaves a missing field null.
            learnt = learnt == null ? Set.of() : Set.copyOf(learnt);
        }

        public State with(String abilityId) {
            Set<String> next = new HashSet<>(learnt);
            next.add(abilityId);
            return new State(next);
        }
    }

    public Discovery {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        pool = List.copyOf(pool);
        if (chance < 0 || chance > 1 || desperate < 0 || novice < 0) {
            throw new DomainException("The discovery " + id + " needs a chance from 0 to 1 and no negative multiplier");
        }
    }

    /**
     * @param known how many of the pool the player knows
     * @param healthFraction the part of their health they have left, from 0 to 1
     * @return the chance that this use teaches them something, from 0 to 1
     */
    public double chanceAt(int known, double healthFraction) {
        double odds = chance;
        if (healthFraction < 1.0 / 3) {
            odds *= desperate;
        }
        if (known < noviceBelow) {
            odds *= novice;
        }
        return Math.max(0, Math.min(1, odds));
    }
}
