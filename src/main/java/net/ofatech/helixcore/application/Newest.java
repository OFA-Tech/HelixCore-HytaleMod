package net.ofatech.helixcore.application;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * For giving powers, which is never done with a lock held. Without the lock an older state can be given last,
 * so it is given again until nothing changed meanwhile.
 */
public final class Newest {

    private Newest() {}

    public static <T> void give(Supplier<T> read, Consumer<T> give) {
        give(read, give, null);
    }

    /**
     * As above, for what a player who leaves takes with them: a read of null means they left, and nothing more is
     * given, except {@code gone} if something had been given already.
     */
    public static <T> void give(Supplier<T> read, Consumer<T> give, T gone) {
        T seen = read.get();
        while (seen != null) {
            give.accept(seen);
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
