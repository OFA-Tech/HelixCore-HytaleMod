package net.ofatech.helixcore.domain.ports;

import java.util.Map;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/** The land as a camp sees it. Every change it makes follows claims and the other guards. */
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

    enum See {
        SAME,
        OTHER,
        UNKNOWN
    }

    enum Put {
        /** The block is there, placed now or before. */
        DONE,
        /** Something else is there, or placing is forbidden. */
        OCCUPIED,
        WAIT
    }

    Cut cut(BlockSpot at, String block);

    See see(BlockSpot at, String block);

    Put put(BlockSpot at, String block);
}
