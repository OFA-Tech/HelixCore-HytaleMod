package net.ofatech.helixcore.application.summon;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;

/** Which bodies of the world can be adopted. The game's adapter reads the facts; the answer is here. */
public final class Adoptable {

    private Adoptable() {}

    /**
     * @param role the creature's role, or {@code null} for what is no creature, such as a player
     * @param summon whether it is out as somebody's summon
     * @return why it cannot be adopted; empty if nothing in the world stops it
     */
    public static Optional<Error> refusal(String role, boolean dead, boolean summon, boolean inEncounter) {
        if (role == null || dead) {
            return Optional.of(notThere());
        }
        if (summon) {
            return Optional.of(Error.conflict(
                    "Individual.Taken", Text.key("helixcore.refusal.creature_taken", "That one cannot be adopted.")));
        }
        if (inEncounter) {
            // Adopting would take it out of the fight's own bookkeeping.
            return Optional.of(Error.conflict(
                    "Individual.InEncounter",
                    Text.key(
                            "helixcore.refusal.creature_in_encounter",
                            "It is part of an encounter that is still running.")));
        }
        return Optional.empty();
    }

    public static Error notThere() {
        return Error.notFound(
                "Individual.NotThere",
                Text.key("helixcore.refusal.creature_not_there", "That creature is not here any more."));
    }

    /** How a body came to be among the loaded ones. */
    public enum Arrival {
        /** Just made: whoever made it knows about it. */
        NEW,
        /** The game handed the same adopted body over to another world. */
        MOVED,
        /** Read from disk. */
        LOADED
    }

    /**
     * @param seen the mark this body had here before, or {@code null}
     * @param mark the mark it has now, or {@code null} for a creature that is not adopted
     */
    public static Arrival arrival(Object seen, Object mark, boolean loaded) {
        return mark != null && seen == mark ? Arrival.MOVED : loaded ? Arrival.LOADED : Arrival.NEW;
    }

    /**
     * @param now the NPC role the body has now
     * @param beforeMounting the role Hytale kept while somebody rides it, or {@code null}
     * @return the role the creature really is
     */
    public static String role(String now, String beforeMounting) {
        return "Empty_Role".equals(now) && beforeMounting != null ? beforeMounting : now;
    }

    /** A revived creature leaves no loot, also once it was set free. */
    public static boolean dropsNothing(boolean revived, boolean freedAfterRevival) {
        return revived || freedAfterRevival;
    }

    /** Whether a spawn lineage is one HelixCore gave, and so one that a release takes away. */
    public static boolean ourLineage(String lineage) {
        return lineage != null && lineage.startsWith(LINEAGE);
    }

    public static final String LINEAGE = "helixcore:";
}
