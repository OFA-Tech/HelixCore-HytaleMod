package net.ofatech.helixcore.domain.model.tribe;

import java.time.Duration;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * One rank of a kind of tribe.
 *
 * @param holders how many may hold it; 0 for any number
 * @param merit what a member needs to rise to it, and to keep it
 * @param served how long a member must have been in the camp to rise to it
 * @param pace how much faster the camp works for each member holding it
 */
public record TribeRank(String id, Text name, int holders, Set<Right> rights, int merit, Duration served, double pace) {

    public enum Right {
        LEAD,
        CUT,
        BUILD,
        PLANT,
        GUARD,
        FORAGE
    }

    public TribeRank {
        Guard.notNull(id, "id");
        Guard.notNull(name, "name");
        Guard.notNull(served, "served");
        rights = Set.copyOf(rights);
    }
}
