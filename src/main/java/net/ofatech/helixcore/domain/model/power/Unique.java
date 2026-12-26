package net.ofatech.helixcore.domain.model.power;

import java.util.List;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A power only one player on the server can hold at a time: a stone, a throne, a title, a unique skill. Whoever
 * holds it carries what it gives; nobody else can claim it until it is let go or taken.
 *
 * @param id unique id, such as {@code mymod:mind-stone}
 * @param name what players see
 * @param gives what its holder carries
 * @param takenByKill whether a player who kills a holder becomes a holder in their place
 * @param holders how many players can hold it at the same time, at least 1
 */
public record Unique(String id, String name, List<Contribution> gives, boolean takenByKill, int holders) {

    public Unique {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        gives = List.copyOf(gives);
        if (holders < 1) {
            throw new IllegalArgumentException("holders must be at least 1");
        }
    }

    /** A power with one holder. */
    public Unique(String id, String name, List<Contribution> gives, boolean takenByKill) {
        this(id, name, gives, takenByKill, 1);
    }
}
