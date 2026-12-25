package net.ofatech.helixcore.infrastructure.persistence;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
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

    /**
     * @param saves opens a player's value
     * @param refused told once for each player whose progress is not being kept
     */
    public PlayerValues(Opener saves, Consumer<PlayerId> refused) {
        this.saves = saves;
        this.refused = refused;
    }

    Optional<String> get(PlayerId player, String key) {
        return saves.open(player, key).read();
    }

    boolean put(PlayerId player, String key, String json) {
        return saves.open(player, key)
                .write(json)
                .onFailure(error -> {
                    if (told.add(player)) {
                        refused.accept(player);
                    }
                })
                .isSuccess();
    }

    /** Keeps JSON that does not hold what it should, so the next save does not destroy it. */
    void keepBroken(PlayerId player, String key, String json) {
        put(player, key + ".broken", json);
    }
}
