package net.ofatech.helixcore.application.action;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Who each linker is tied to, and whom a link or a curse can reach at all. */
public final class Links<T> {

    private record Tie<T>(T to, long until) {}

    private final Map<UUID, Tie<T>> ties = new ConcurrentHashMap<>();
    private final Predicate<UUID> warded;

    public Links(Predicate<UUID> warded) {
        this.warded = warded;
    }

    /** @param holder whose powers the target carries, or {@code null} for one that holds none */
    public void link(UUID linker, UUID holder, T target, long until) {
        if (holder == null || !warded.test(holder)) {
            ties.put(linker, new Tie<>(target, until));
        }
    }

    /** The linker's target; a link whose time is up or whose target is gone ends here. */
    public Optional<T> linked(UUID linker, long now, Predicate<T> there) {
        Tie<T> tie = ties.get(linker);
        if (tie == null) {
            return Optional.empty();
        }
        if (now >= tie.until() || !there.test(tie.to())) {
            ties.remove(linker);
            return Optional.empty();
        }
        return Optional.of(tie.to());
    }

    /** Only those who hold powers can be cursed. */
    public boolean curses(UUID holder) {
        return holder != null && !warded.test(holder);
    }

    public void forget(UUID linker) {
        ties.remove(linker);
    }
}
