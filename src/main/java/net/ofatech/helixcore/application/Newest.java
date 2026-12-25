package net.ofatech.helixcore.application;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * For giving powers, which is never done with a lock held. Without the lock an older state can be given last,
 * so it is given again until nothing changed meanwhile.
 */
public final class Newest {

    private Newest() {}

    private static final int ROUNDS = 10;

    private static volatile Consumer<String> log = line -> {};
    private static final AtomicBoolean told = new AtomicBoolean();

    /** @param lines where a state that never stops changing is written, once */
    public static void log(Consumer<String> lines) {
        log = lines;
    }

    public static <T> void give(Supplier<T> read, Consumer<T> give) {
        give(read, give, null);
    }

    /**
     * As above, for what a player who leaves takes with them: a read of null means they left, and nothing more is
     * given, except {@code gone} if something had been given already.
     */
    public static <T> void give(Supplier<T> read, Consumer<T> give, T gone) {
        T seen = read.get();
        int rounds = 0;
        while (seen != null) {
            give.accept(seen);
            if (++rounds > ROUNDS) {
                if (told.compareAndSet(false, true)) {
                    log.accept(
                            "Powers kept changing while they were given; the last ones given stay until the next change.");
                }
                return;
            }
            T now = read.get();
            if (Objects.equals(seen, now)) {
                return;
            }
            if (now == null) {
                give.accept(gone);
                return;
            }
            seen = now;
        }
    }
}
