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
    private volatile java.util.function.Predicate<String> gameHas = name -> false;
    private volatile java.util.function.BiConsumer<String, Boolean> gameSet = (name, on) -> {};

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
        gameSet.accept(name, on);
        if (on) {
            raised.accept(name);
        }
        return true;
    }

    @Override
    public boolean has(String name) {
        synchronized (this) {
            if (flags.contains(name)) {
                return true;
            }
        }
        return gameHas.test(name);
    }

    /**
     * Ties the flags to the game's own, which its creatures and blocks can read and set.
     *
     * @param has whether the game has a flag of that name set
     * @param set tells the game a flag was set or cleared
     */
    public void game(java.util.function.Predicate<String> has, java.util.function.BiConsumer<String, Boolean> set) {
        gameHas = has;
        gameSet = set;
    }

    @Override
    public synchronized Set<String> all() {
        return new TreeSet<>(flags);
    }
}
