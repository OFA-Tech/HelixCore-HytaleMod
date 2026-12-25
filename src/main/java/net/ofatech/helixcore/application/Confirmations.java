package net.ofatech.helixcore.application;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;

/** For a command that asks before it acts: the same use again, soon enough, does it. */
public final class Confirmations {

    public static final long SECONDS = 30;

    private record Asked(String what, long until) {}

    private final Clock clock;
    private final Map<PlayerId, Asked> asked = new ConcurrentHashMap<>();

    public Confirmations(Clock clock) {
        this.clock = clock;
    }

    /**
     * @param what what would happen; anything else than last time asks again
     * @return whether the player was asked this a moment ago; otherwise remembers that they are now
     */
    public boolean confirmed(PlayerId player, String what) {
        long now = clock.instant().getEpochSecond();
        Asked before = asked.remove(player);
        if (before != null && before.what().equals(what) && now <= before.until()) {
            return true;
        }
        asked.put(player, new Asked(what, now + SECONDS));
        return false;
    }
}
