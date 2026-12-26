package net.ofatech.helixcore.domain.model.summon;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * A creature a player can keep and call to their side: a shadow soldier, a familiar, a pet. A player owns a number
 * of each kind and calls them out one at a time.
 *
 * @param id unique id, for example {@code mymod:shadow-knight}
 * @param name the name players see
 * @param role the game's NPC role that is spawned for it
 * @param capturedFrom the NPC role whose death lets the killer capture one, as a shadow is raised from the fallen;
 *     empty for summons only given through the API
 * @param max the most of this kind one player can own
 * @param bond what ties it to its owner while it is out: a familiar's gifts, a stand's shared pain
 */
public record Summon(String id, String name, String role, Optional<String> capturedFrom, int max, Bond bond) {

    /** A summon with no bond: it fights beside its owner and nothing more. */
    public Summon(String id, String name, String role, Optional<String> capturedFrom, int max) {
        this(id, name, role, capturedFrom, max, Bond.NONE);
    }

    /**
     * @return this summon tied to its owner in the way given
     */
    public Summon withBond(Bond tie) {
        return new Summon(id, name, role, capturedFrom, max, tie);
    }

    /**
     * What ties a partner to its owner while it is out.
     *
     * @param gives what the owner carries while at least one is out: a witch's cat that sharpens her magic
     * @param upkeep what each one out costs its owner every second; when it cannot be paid they all go
     * @param leash how far it may stray, in blocks, before it is brought back to its owner; zero for no leash
     * @param sharedDamage the part of every hit it takes that its owner takes in its place, from 0 to 1: a
     *     stand is 1, so that hurting it hurts its user and it never dies by itself
     */
    public record Bond(List<Contribution> gives, Optional<Cost> upkeep, double leash, double sharedDamage) {

        public static final Bond NONE = new Bond(List.of(), Optional.empty(), 0, 0);

        public Bond {
            gives = List.copyOf(gives);
            Guard.notNull(upkeep, "upkeep");
            if (leash < 0 || sharedDamage < 0 || sharedDamage > 1) {
                throw new DomainException("A leash cannot be negative, and shared damage is a part from 0 to 1");
            }
        }
    }

    /** What one creature has been told; NONE leaves it to its own nature. */
    public enum Stance {
        NONE,
        FOLLOW,
        STAY,
        WANDER,
        PROTECT
    }

    /** What an owner tells every partner they have out. */
    public enum Order {
        /** Fight what the owner fights and whoever hurts the owner. The way they start. */
        ASSIST,
        /** Attack nothing by the owner's doing. */
        PASSIVE,
        /** Come to the owner's side at once. */
        RECALL
    }

    /**
     * What is saved about one player's summons.
     *
     * @param owned how many of each kind they own, by summon id
     */
    public record State(Map<String, Integer> owned) {

        public static final State EMPTY = new State(Map.of());

        public State {
            // Gson leaves a missing field null.
            owned = owned == null ? Map.of() : Map.copyOf(owned);
        }

        public State with(String summonId, int count) {
            Map<String, Integer> next = new HashMap<>(owned);
            next.put(summonId, count);
            return new State(next);
        }
    }

    public Summon {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notBlank(role, "role");
        Guard.notNull(capturedFrom, "capturedFrom");
        Guard.notNull(bond, "bond");
        if (max < 1) {
            throw new DomainException("Summon " + id + " needs a maximum of at least one");
        }
    }
}
