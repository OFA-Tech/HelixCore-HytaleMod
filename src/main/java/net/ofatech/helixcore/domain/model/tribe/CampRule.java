package net.ofatech.helixcore.domain.model.tribe;

import net.ofatech.controlcore.domain.model.block.BlockSpot;

/**
 * Another mod's say over what a camp is about to do. Asked on a world's thread while the camp takes its turn, so answer
 * at once and wait for nothing.
 */
public interface CampRule {

    default boolean mayFound(String kind, BlockSpot centre) {
        return true;
    }

    default boolean mayFell(Camp camp, BlockSpot base) {
        return true;
    }

    /**
     * @param layer the hut layer about to be paid for, from 1
     */
    default boolean mayBuild(Camp camp, int layer) {
        return true;
    }
}
