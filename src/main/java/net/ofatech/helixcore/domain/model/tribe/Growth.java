package net.ofatech.helixcore.domain.model.tribe;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/**
 * How a camp grows.
 *
 * @param village it has been one once, and stays one
 * @param sinceMember running time since its last new member; away from its land it stops at one member's wait
 * @param bushes food bushes noted while the land was loaded
 * @param arriving a new member whose record is being made, null otherwise
 * @param knowledge what the camp has learnt from its own finished work; it never goes down
 * @param town it has been one once, and stays one
 * @param raided when it was last raided, in epoch milliseconds; 0 for never
 */
public record Growth(
        boolean village,
        Duration sinceMember,
        List<BlockSpot> bushes,
        UUID arriving,
        double knowledge,
        boolean town,
        long raided) {

    public static final Growth NONE = new Growth(false, Duration.ZERO, List.of(), null, 0, false, 0);

    public static final Duration BETWEEN_MEMBERS = Duration.ofMinutes(30);
    public static final int FOOD_FOR_MEMBER = 10;
    /** What every camp learns: at the first mark a member costs less, at the second there is one more warrior. */
    public static final int KNOWS_STORES = 50;

    public static final int FOOD_FOR_MEMBER_STORED = 8;
    public static final int KNOWS_DRILL = 150;

    public int memberCost() {
        return knowledge >= KNOWS_STORES ? FOOD_FOR_MEMBER_STORED : FOOD_FOR_MEMBER;
    }

    public boolean drilled() {
        return knowledge >= KNOWS_DRILL;
    }

    public static final int MEMBERS_PER_HUT = 4;
    public static final int MOST_BUSHES = 16;
    public static final int HUTS_FOR_VILLAGE = 2;
    public static final int MEMBERS_FOR_VILLAGE = 8;
    public static final int HUTS_FOR_TOWN = 4;
    public static final int MEMBERS_FOR_TOWN = 16;

    public Growth {
        sinceMember = sinceMember == null ? Duration.ZERO : sinceMember;
        bushes = bushes == null ? List.of() : List.copyOf(bushes);
    }

    public Growth(boolean village, Duration sinceMember, List<BlockSpot> bushes, UUID arriving) {
        this(village, sinceMember, bushes, arriving, 0, false, 0);
    }

    public Growth learned(double more) {
        return new Growth(village, sinceMember, bushes, arriving, knowledge + more, town, raided);
    }

    public Growth toVillage() {
        return new Growth(true, sinceMember, bushes, arriving, knowledge, town, raided);
    }

    public Growth toTown() {
        return new Growth(village, sinceMember, bushes, arriving, knowledge, true, raided);
    }

    public Growth waited(Duration more) {
        return new Growth(village, sinceMember.plus(more), bushes, arriving, knowledge, town, raided);
    }

    public Growth noting(List<BlockSpot> next) {
        return new Growth(village, sinceMember, next, arriving, knowledge, town, raided);
    }

    public Growth expecting(UUID id) {
        return new Growth(village, sinceMember, bushes, id, knowledge, town, raided);
    }

    /** The member is in, and the wait starts again. */
    public Growth arrived() {
        return new Growth(village, Duration.ZERO, bushes, null, knowledge, town, raided);
    }

    public Growth raidedAt(long millis) {
        return new Growth(village, sinceMember, bushes, arriving, knowledge, town, millis);
    }
}
