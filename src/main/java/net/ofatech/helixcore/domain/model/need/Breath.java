package net.ofatech.helixcore.domain.model.need;

import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * What a body must find in the air to breathe it: enough, and not too much, of one gas. Where the air does not
 * fit, the body holds its breath exactly as it does under water: the game's own breath bar drains and the game's
 * own drowning follows. Nothing here keeps a meter.
 *
 * <p>A player has the requirement while the trait named by {@link #id} is above zero, so a race gives it through
 * a gene with a trait bonus of 1 on that id.
 *
 * @param id the requirement's id, which is also the id of the trait that gives it, such as {@code mymod:needs-oxygen}
 * @param gas the gas, by name, such as {@code oxygen}
 * @param least the smallest share of the air the gas must be, from 0 to 1
 * @param most the largest share it may be
 * @param warning what the player is told when they walk into air that does not fit; empty for nothing
 */
public record Breath(String id, String gas, double least, double most, String warning) {

    public Breath {
        Guard.notBlank(id, "id");
        Guard.notBlank(gas, "gas");
        Guard.notNull(warning, "warning");
        if (least < 0 || most > 1 || least > most) {
            throw new DomainException("The breath " + id + " needs shares from 0 to 1, the least first");
        }
    }

    /**
     * @param air the air somewhere
     * @return whether a body with this requirement can breathe it
     */
    public boolean fits(Air air) {
        double share = air.share(gas);
        return share >= least && share <= most;
    }
}
