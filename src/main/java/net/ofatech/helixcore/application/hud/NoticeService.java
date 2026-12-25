package net.ofatech.helixcore.application.hud;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.ports.NoticeHud;

/**
 * Shows a player one notice at a time, each for a few seconds: a level gained, a quest claimed. Notices that
 * arrive together wait their turn instead of covering each other.
 */
public final class NoticeService {

    /** How long one notice stays. */
    public static final Duration SHOWN_FOR = Duration.ofSeconds(5);

    // More than this waiting means something is firing in a loop; the oldest are dropped.
    private static final int MOST_WAITING = 8;

    private record Notice(String title, String body) {}

    private final NoticeHud hud;
    private final Clock clock;
    private final Map<PlayerId, Deque<Notice>> waiting = new ConcurrentHashMap<>();
    private final Map<PlayerId, Instant> until = new ConcurrentHashMap<>();

    public NoticeService(NoticeHud hud, Clock clock) {
        this.hud = hud;
        this.clock = clock;
    }

    /** Shows a notice now, or after the ones already waiting. */
    public synchronized void post(PlayerId player, String title, String body) {
        Deque<Notice> queue = waiting.computeIfAbsent(player, id -> new ArrayDeque<>());
        if (queue.size() == MOST_WAITING) {
            queue.removeFirst();
        }
        queue.addLast(new Notice(title, body));
        if (!until.containsKey(player)) {
            next(player);
        }
    }

    /** Called every second: replaces or hides the notices whose time is over. */
    public synchronized void tick() {
        Instant now = clock.instant();
        for (PlayerId player : until.keySet().toArray(new PlayerId[0])) {
            if (!now.isBefore(until.get(player))) {
                next(player);
            }
        }
    }

    /** Drops what is kept for a player who left. */
    public synchronized void forget(PlayerId player) {
        waiting.remove(player);
        until.remove(player);
    }

    // Called under the lock: the hud only queues work for the player's world and runs no code of another mod.
    private void next(PlayerId player) {
        Deque<Notice> queue = waiting.get(player);
        Notice notice = queue == null ? null : queue.pollFirst();
        if (notice == null) {
            until.remove(player);
            hud.hide(player);
        } else {
            until.put(player, clock.instant().plus(SHOWN_FOR));
            hud.show(player, notice.title(), notice.body());
        }
    }
}
