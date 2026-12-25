package net.ofatech.helixcore.domain.model.tribe;

import java.time.Duration;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * One member of a camp. The times are the camp's running time: a stopped camp or server adds nothing.
 *
 * @param id its creature record
 */
public record Member(UUID id, String rank, Duration inRank, Duration inCamp, double merit) {

    public Member {
        Guard.notNull(id, "id");
        Guard.notNull(rank, "rank");
        Guard.notNull(inRank, "inRank");
        Guard.notNull(inCamp, "inCamp");
    }
}
