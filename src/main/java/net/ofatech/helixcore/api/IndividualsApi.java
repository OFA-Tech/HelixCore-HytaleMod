package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.individual.Individual;

/** Creatures with a saved record of their own. So far these are named summons. */
public interface IndividualsApi {

    record Change(Kind kind, Individual individual) {
        public enum Kind {
            MADE,
            CHANGED,
            ENDED
        }
    }

    List<Individual> of(PlayerId owner);

    /** Every record there is, for admins. */
    List<Individual> all();

    Optional<Individual> find(UUID id);

    /** Gives one of the owner's unnamed summons of this kind a name and a record. */
    Result<Individual> name(PlayerId owner, String summonId, String name);

    Result<Individual> rename(PlayerId owner, UUID id, String name);

    Result<Individual> call(PlayerId owner, UUID id);

    Result<Individual> sendAway(PlayerId owner, UUID id);

    /** Deletes the record. The summon stays owned, without a name. */
    Result<Individual> release(PlayerId owner, UUID id);

    /** For admins: takes a name away. */
    Result<Individual> resetName(UUID id);

    /**
     * @return how many records are there but cannot be read
     */
    Damaged damaged();

    /**
     * @param records how many records are there but cannot be read; each counts toward the server's limit
     * @param ownerUnknown how many of them do not say whose they are, so count toward nobody's
     */
    record Damaged(int records, int ownerUnknown) {}

    /** Listeners are told on HelixCore's news thread, never under its locks. */
    Subscription listen(Consumer<Change> listener);
}
