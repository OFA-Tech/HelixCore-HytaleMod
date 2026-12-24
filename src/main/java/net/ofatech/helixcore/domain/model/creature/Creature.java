package net.ofatech.helixcore.domain.model.creature;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;

/**
 * What every NPC of a role is in HelixCore: a boss, a ranked mob, a shadow soldier. Such an NPC holds powers the
 * way a player does (abilities, traits, forms, energies) and uses its abilities by itself, following its tactics.
 * Everywhere a player is asked for, an NPC is named by its entity id.
 *
 * @param role the game's NPC role this applies to
 * @param minLevel the lowest level one spawns with
 * @param maxLevel the highest level one spawns with
 * @param gives what every one of them has
 * @param perLevel traits that grow with its level: the bonus is {@code base + perPoint * level}
 * @param tactics when it uses which ability; the abilities are granted with them
 * @param memory how it remembers players; empty if it does not
 */
public record Creature(
        String role,
        int minLevel,
        int maxLevel,
        List<Contribution> gives,
        List<Scaling> perLevel,
        List<Tactic> tactics,
        Optional<CreatureMemory.Rules> memory) {

    /** A creature that does not remember players. */
    public Creature(
            String role,
            int minLevel,
            int maxLevel,
            List<Contribution> gives,
            List<Scaling> perLevel,
            List<Tactic> tactics) {
        this(role, minLevel, maxLevel, gives, perLevel, tactics, Optional.empty());
    }

    /**
     * One ability a creature uses by itself while it fights.
     *
     * @param abilityId the ability
     * @param every how long it waits between uses, on top of the ability's own cooldown
     * @param healthBelow it only uses the ability while its health is below this part of its maximum; 1 for always
     */
    public record Tactic(String abilityId, Duration every, double healthBelow) {

        public Tactic {
            Guard.notBlank(abilityId, "abilityId");
            Guard.notNull(every, "every");
            if (every.isNegative() || healthBelow <= 0 || healthBelow > 1) {
                throw new DomainException(
                        "A tactic needs a wait of zero or more and a health part above 0 and at most 1");
            }
        }
    }

    public Creature {
        Guard.notBlank(role, "role");
        Guard.notNull(memory, "memory");
        gives = List.copyOf(Guard.notNull(gives, "gives"));
        perLevel = List.copyOf(Guard.notNull(perLevel, "perLevel"));
        tactics = List.copyOf(Guard.notNull(tactics, "tactics"));
        if (minLevel < 1 || maxLevel < minLevel) {
            throw new DomainException("Creature " + role + " needs levels of at least one, the lowest first");
        }
    }

    /**
     * @param level the level of one of them
     * @return everything it has at that level: what all of them have, what grows with the level, and the
     *     abilities of its tactics
     */
    public List<Contribution> at(int level) {
        List<Contribution> all = new ArrayList<>(gives);
        for (Scaling scale : perLevel) {
            all.add(new Contribution.TraitBonus(scale.traitId(), scale.base() + scale.perPoint() * level));
        }
        for (Tactic tactic : tactics) {
            all.add(new Contribution.AbilityGrant(tactic.abilityId()));
        }
        return all;
    }
}
