package net.ofatech.helixcore.application.power;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The players the server holds frozen, whose movement HelixCore leaves alone. Listing them walks every player the
 * server knows, so it is read when something changes and not at each write.
 */
public final class Frozen {

    private final Supplier<Collection<UUID>> frozen;
    private final Consumer<UUID> released;
    private volatile Set<UUID> held = Set.of();

    /**
     * @param frozen reads who is frozen now
     * @param released told of each player who no longer is
     */
    public Frozen(Supplier<Collection<UUID>> frozen, Consumer<UUID> released) {
        this.frozen = frozen;
        this.released = released;
    }

    public void read() {
        Set<UUID> freed;
        synchronized (this) {
            freed = new HashSet<>(held);
            held = Set.copyOf(frozen.get());
            freed.removeAll(held);
        }
        freed.forEach(released);
    }

    public boolean holds(UUID player) {
        return held.contains(player);
    }
}
