package net.ofatech.helixcore.application.tribe;

import java.util.HashMap;
import java.util.Map;
import net.ofatech.helixcore.domain.ports.LostStore;

/**
 * Which races are not owed a tribe yet: one whose only tribe died out waits {@link #DAYS} game days, one whose only
 * tribe an admin removed waits for ever. While the file cannot be read every race waits.
 */
public final class LostTribes {

    static final long DAYS = 7;
    private static final long REMOVED = -1;

    private final LostStore store;
    // Null until read, and for ever if it cannot be.
    private Map<String, Long> lost;
    private boolean read;
    // The main world has not told its day yet.
    private long today = -1;

    public LostTribes(LostStore store) {
        this.store = store;
    }

    /** The game day of the main world. */
    public synchronized void today(long day) {
        today = day;
    }

    synchronized void diedOut(String race) {
        put(race, Math.max(0, today));
    }

    synchronized void removed(String race) {
        put(race, REMOVED);
    }

    synchronized boolean waits(String race) {
        if (lost() == null) {
            return true;
        }
        Long since = lost.get(race);
        // A day in the future means the world's time was set back.
        return since != null && (since == REMOVED || today < 0 || today >= since && today - since < DAYS);
    }

    private void put(String race, long value) {
        if (lost() != null) {
            lost.put(race, value);
            store.save(Map.copyOf(lost));
        }
    }

    private Map<String, Long> lost() {
        if (!read) {
            read = true;
            lost = store.load().<Map<String, Long>>map(HashMap::new).orElse(null);
        }
        return lost;
    }
}
