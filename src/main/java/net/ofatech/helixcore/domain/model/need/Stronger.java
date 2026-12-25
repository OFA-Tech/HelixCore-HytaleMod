package net.ofatech.helixcore.domain.model.need;

import java.util.List;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;

/**
 * What a danger of a place gives the bodies that thrive in it.
 *
 * @param trait who it is for: everyone with this trait
 * @param danger the danger's id, such as {@code multiversaltale:radiation}
 * @param gives the bonuses at full strength; less of them where the danger is weaker
 */
public record Stronger(String trait, String danger, List<TraitBonus> gives) {

    public Stronger {
        Guard.notBlank(trait, "trait");
        Guard.notBlank(danger, "danger");
        gives = List.copyOf(gives);
    }
}
