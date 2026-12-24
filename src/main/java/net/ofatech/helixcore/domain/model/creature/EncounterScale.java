package net.ofatech.helixcore.domain.model.creature;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;

/**
 * How the creatures of an encounter grow with the number of players in it.
 *
 * @param encounter the encounter's id
 * @param perPlayer traits that grow: the bonus is {@code base + perPoint * extra}, where extra is the number of
 *     players beyond the first when the creature appeared
 * @param most the most extra players that count
 */
public record EncounterScale(String encounter, List<Scaling> perPlayer, int most) {

    public EncounterScale {
        Guard.notBlank(encounter, "encounter");
        perPlayer = List.copyOf(Guard.notNull(perPlayer, "perPlayer"));
        if (most < 1) {
            throw new IllegalArgumentException("The scaling of " + encounter + " must count at least one extra player");
        }
    }

    /**
     * @return what a creature of this encounter has on top, for that many players beyond the first
     */
    public List<Contribution> at(int extra) {
        List<Contribution> all = new ArrayList<>();
        int counted = Math.clamp(extra, 0, most);
        for (Scaling scale : perPlayer) {
            all.add(new Contribution.TraitBonus(scale.traitId(), scale.base() + scale.perPoint() * counted));
        }
        return all;
    }
}
