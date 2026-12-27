package net.ofatech.helixcore.domain.model.tribe;

import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/**
 * Something that happened to a camp, told after it was saved.
 *
 * @param camp how it is after the change; for {@link What#ENDED}, how it was last; for {@link What#UNTIED}, with the tie
 *     that ended
 * @param member who joined, died or changed rank, else null
 * @param at the base of a felled tree, else null
 */
public record CampChange(Camp camp, What what, UUID member, BlockSpot at) {

    public enum What {
        FOUNDED,
        MEMBER_JOINED,
        MEMBER_DIED,
        RANK_CHANGED,
        TREE_FELLED,
        HUT_FINISHED,
        TIED,
        UNTIED,
        ENDED
    }
}
