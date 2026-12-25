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
}
