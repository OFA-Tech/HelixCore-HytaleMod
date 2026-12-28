package net.ofatech.helixcore.infrastructure.persistence;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.model.PlayerId;

/** The mod's saved values of each player, every one with a version number. */
public final class PlayerValues {

    /** Opens one value of a player. */
    @FunctionalInterface
    public interface Opener {
        Save open(PlayerId player, String key);
    }

    private final Opener saves;
    private final Consumer<PlayerId> refused;
    private final Set<PlayerId> told = ConcurrentHashMap.newKeySet();
    private final Set<String> keys = ConcurrentHashMap.newKeySet();
    // Values that could not be read and have no copy: saving them would destroy the only one there is.
    private final Set<String> uncopied = ConcurrentHashMap.newKeySet();
    private volatile BiConsumer<PlayerId, String> unread = (player, what) -> {};
    private volatile BiConsumer<String, Throwable> unsaved = (what, error) -> {};
    // Per value, the players whose latest save of it failed.
    private final Map<String, Set<UUID>> behind = new HashMap<>();

    /**
     * @param saves opens a player's value
     * @param refused told once for each player whose progress is not being kept
     */
    public PlayerValues(Opener saves, Consumer<PlayerId> refused) {
        this.saves = saves;
        this.refused = refused;
    }

    /** Every store names its value here, so {@link #keeps} knows all of them. */
    void uses(String key) {
        keys.add(key);
    }

    /** @return whether every value the mod uses for this player can be saved */
    public boolean keeps(PlayerId player) {
        return keys.stream().allMatch(key -> {
            if (behind(player, key)) {
                return false;
            }
            if (uncopied.contains(player.value() + "|" + key)) {
                return false;
            }
            Save.State state = saves.open(player, key).state();
            return state != Save.State.NEWER && state != Save.State.UPGRADE_FAILED && state != Save.State.UNREADABLE;
        });
    }

    Optional<String> get(PlayerId player, String key) {
        return saves.open(player, key).read();
    }

    /** @param listener told when a player's value cannot be read, with what became of it, for the player and the log */
    public void onUnread(BiConsumer<PlayerId, String> listener) {
        unread = listener;
    }

    /** @param listener told once when a value stops being saved, until it is saved again for everyone */
    public void onUnsaved(BiConsumer<String, Throwable> listener) {
        unsaved = listener;
    }

    private synchronized boolean behind(PlayerId player, String key) {
        return behind.getOrDefault(key, Set.of()).contains(player.value());
    }

    private synchronized void saved(PlayerId player, String key) {
        Set<UUID> waiting = behind.get(key);
        if (waiting != null && waiting.remove(player.value()) && waiting.isEmpty()) {
            behind.remove(key);
        }
    }

    private synchronized void failed(PlayerId player, String key, Throwable cause) {
        if (!behind.containsKey(key)) {
            unsaved.accept("Could not save " + key + " for " + player.value(), cause);
        }
        behind.computeIfAbsent(key, k -> new HashSet<>()).add(player.value());
    }

    boolean put(PlayerId player, String key, Supplier<String> json) {
        if (uncopied.contains(player.value() + "|" + key)) {
            tell(player);
            return false;
        }
        Throwable cause;
        try {
            var written = saves.open(player, key).write(json.get());
            if (written.isSuccess()) {
                saved(player, key);
                return true;
            }
            cause = new IllegalStateException(written.error().code());
        } catch (Exception | LinkageError e) {
            cause = e;
        }
        failed(player, key, cause);
        tell(player);
        return false;
    }

    private void tell(PlayerId player) {
        if (told.add(player)) {
            refused.accept(player);
        }
    }

    /** Keeps JSON that does not hold what it should, under a name of its own, before anything is saved over it. */
    void keepBroken(PlayerId player, String key, String json) {
        // Bounded, so names that all refuse to open cannot hold the thread.
        for (int number = 1; number <= 100; number++) {
            String name = key + ".broken" + (number == 1 ? "" : "-" + number);
            Save copy = saves.open(player, name);
            Optional<String> there = copy.read();
            if (there.filter(json::equals).isPresent()) {
                uncopied.remove(player.value() + "|" + key);
                return;
            }
            if (there.isPresent() || copy.state() == Save.State.NEWER || copy.state() == Save.State.UNREADABLE) {
                continue;
            }
            if (copy.write(json).isSuccess()) {
                uncopied.remove(player.value() + "|" + key);
                unread.accept(player, key + " could not be read; it was kept as " + name + " and starts empty");
            } else if (uncopied.add(player.value() + "|" + key)) {
                unread.accept(player, key + " could not be read or copied; it is left as it is and not saved");
            }
            return;
        }
        if (uncopied.add(player.value() + "|" + key)) {
            unread.accept(
                    player, key + " could not be read and has too many copies; it is left as it is and not saved");
        }
    }

    /**
     * A player who left is told again next time. What has no copy stays blocked: a save that was still on its way
     * would destroy the only one there is.
     */
    public void forget(PlayerId player) {
        told.remove(player);
        synchronized (this) {
            behind.values().forEach(waiting -> waiting.remove(player.value()));
            behind.values().removeIf(Set::isEmpty);
        }
    }
}
