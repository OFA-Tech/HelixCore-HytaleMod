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
    private final Consumer<UUID> taken;
    private volatile Set<UUID> held = Set.of();

    /**
     * @param frozen reads who is frozen now
     * @param released told of each player who no longer is
     * @param taken told of each player who has just become frozen
     */
    public Frozen(Supplier<Collection<UUID>> frozen, Consumer<UUID> released, Consumer<UUID> taken) {
        this.frozen = frozen;
        this.released = released;
        this.taken = taken;
    }

    public void read() {
        Set<UUID> freed;
        Set<UUID> caught;
        synchronized (this) {
            freed = new HashSet<>(held);
            held = Set.copyOf(frozen.get());
            caught = new HashSet<>(held);
            caught.removeAll(freed);
            freed.removeAll(held);
        }
        freed.forEach(released);
        caught.forEach(taken);
    }

    public boolean holds(UUID player) {
        return held.contains(player);
    }
}
