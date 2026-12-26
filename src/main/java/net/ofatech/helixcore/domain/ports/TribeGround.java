package net.ofatech.helixcore.domain.ports;

import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/**
 * The land as a camp sees it. A change inside a claim, within 32 blocks of a claim or a home, or refused by a guard is
 * {@code Forbidden}; while claims cannot be read it is {@code Wait}.
 */
public interface TribeGround {

    sealed interface Cut {
        /** The block is gone and these items are the camp's; nothing fell to the ground. */
        record Taken(Map<String, Integer> items) implements Cut {}

        /** That block is not there. */
        record Gone() implements Cut {}

        record Forbidden() implements Cut {}

        /** Not now: unloaded land, unreadable claims or too many changes at once. */
        record Wait() implements Cut {}
    }

    enum Put {
        /** The block is there, placed now or before. */
        DONE,
        /** Something else is there. */
        OCCUPIED,
        /** A claim, a home or a guard says no. */
        FORBIDDEN,
        WAIT
    }

    /** While claims cannot be read a camp starts nothing, pays nothing and puts nothing back. */
    default boolean claimsUnreadable() {
        return false;
    }

    /** Whether a claim, a home or a guard keeps the camp away from this spot. */
    default boolean offLimits(BlockSpot at) {
        return false;
    }

    Cut cut(BlockSpot at, String block);

    /** The id of the block there, {@code Empty} for air; nothing when the land cannot be read. */
    Optional<String> block(BlockSpot at);

    Put put(BlockSpot at, String block, int rotation);
}
