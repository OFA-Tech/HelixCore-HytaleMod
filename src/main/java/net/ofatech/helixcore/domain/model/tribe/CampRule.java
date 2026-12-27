package net.ofatech.helixcore.domain.model.tribe;

import net.ofatech.controlcore.domain.model.PlayerId;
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
     * Whether a group may befriend a camp. Unlike the others it is asked twice, on the thread of whoever asks: before
     * the berries are taken, and again as the tie is saved.
     */
    default boolean mayTie(Camp camp, String group, PlayerId player) {
        return true;
    }

    /**
     * Whether a befriended camp's warriors may go for this player, who is at war with its group. Asked every second
     * while such a player is near.
     */
    default boolean mayAttack(Camp camp, PlayerId player) {
        return true;
    }

    /**
     * @param layer the hut layer about to be paid for, from 1
     */
    default boolean mayBuild(Camp camp, int layer) {
        return true;
    }

    /** Asked while a village is big enough to become a town, each time it grows. A town is not asked about again. */
    default boolean mayBecomeTown(Camp camp) {
        return true;
    }
}
