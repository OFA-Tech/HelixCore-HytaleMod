package net.ofatech.helixcore.domain.model.creature;

import java.util.List;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * The level range of a whole world: a content pack or an admin sets it, and a creature of a role HelixCore knows
 * that spawns there is leveled inside it instead of inside its role's own range.
 *
 * @param world the world's name
 * @param lowest the lowest level a creature spawns with there
 * @param highest the highest level a creature spawns with there
 * @param hunters roles the pack allows to visit strong players
 */
public record Area(String world, int lowest, int highest, List<String> hunters) {

    public Area(String world, int lowest, int highest) {
        this(world, lowest, highest, List.of());
    }

    public Area {
        Guard.notBlank(world, "world");
        hunters = hunters == null ? List.of() : hunters.stream().distinct().toList();
        hunters.forEach(role -> Guard.notBlank(role, "hunterRole"));
        if (lowest < 1 || highest < lowest) {
            throw new DomainException("Area " + world + " needs levels of at least one, the lowest first");
        }
    }
}
