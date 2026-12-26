package net.ofatech.helixcore.application.genetics;

import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Passes each online player's sickness on to the gene changes, once a second. */
public final class GeneSickness {

    private static final Function<PlayerId, Optional<GeneChanges.Sickness>> NONE = player -> Optional.empty();

    private final GeneChanges changes;
    private volatile Function<PlayerId, Optional<GeneChanges.Sickness>> doses = NONE;

    public GeneSickness(GeneChanges changes) {
        this.changes = changes;
    }

    /** Where the sickness is read from, while a mod that knows it is there. */
    public void doses(Function<PlayerId, Optional<GeneChanges.Sickness>> from) {
        doses = from;
    }

    public void noDoses() {
        doses = NONE;
    }

    public void second(PlayerId player, boolean canBeHurt) {
        doses.apply(player)
                .ifPresent(now -> changes.second(
                        player,
                        canBeHurt
                                ? now
                                : new GeneChanges.Sickness(now.quick(), now.sick(), now.ill(), true, now.treated())));
    }

    /** Medicine was taken. */
    public void treated(PlayerId player) {
        changes.medicine(player);
    }

    /** An admin took the sickness away: nothing is left to roll for, as after medicine. */
    public void cleared(PlayerId player) {
        changes.medicine(player);
    }

    /** Whether the player was warned and nothing is decided yet. */
    public boolean warned(PlayerId player) {
        return changes.warned(player);
    }
}
