package net.ofatech.helixcore.application.progress;

import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.ofatech.helixcore.api.FlagsApi;
import net.ofatech.helixcore.domain.ports.FlagStore;

/** The flags of the whole server. */
public final class FlagService implements FlagsApi {

    private final Set<String> flags = new TreeSet<>();
    private final FlagStore store;
    private volatile Consumer<String> raised = name -> {};

    public FlagService(FlagStore store) {
        this.store = store;
        flags.addAll(store.load());
    }

    /**
     * @param listener hears the name of a flag when it goes from clear to set
     */
    public void onRaised(Consumer<String> listener) {
        raised = listener;
    }

    @Override
    public boolean set(String name, boolean on) {
        synchronized (this) {
            if (name == null || name.isBlank() || !(on ? flags.add(name) : flags.remove(name))) {
                return false;
            }
            store.save(Set.copyOf(flags));
        }
        if (on) {
            raised.accept(name);
        }
        return true;
    }

    @Override
    public synchronized boolean has(String name) {
        return flags.contains(name);
    }

    @Override
    public synchronized Set<String> all() {
        return new TreeSet<>(flags);
    }
}
