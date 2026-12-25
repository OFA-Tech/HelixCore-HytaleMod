package net.ofatech.helixcore.domain.model.tribe;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/** A wild plant on a plot, as it stood when the land was new. */
public record Plant(BlockSpot at, String block) {

    public Plant {
        Guard.notNull(at, "at");
        Guard.notNull(block, "block");
    }
}
