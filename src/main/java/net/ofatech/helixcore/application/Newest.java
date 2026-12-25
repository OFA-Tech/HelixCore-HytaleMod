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
        T seen;
        do {
            seen = read.get();
            give.accept(seen);
        } while (!Objects.equals(seen, read.get()));
    }
}
