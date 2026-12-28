package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.ports.StateStore;

/**
 * Keeps a feature's state as one JSON value among the player's saved values. For states Gson reads and writes as
 * they are: records of numbers, text, lists, sets and maps.
 *
 * @param <T> the feature's state
 */
public final class JsonStateStore<T> implements StateStore<T> {

    private static final Gson GSON = SavedJson.GSON;

    private final PlayerValues data;
    private final String key;
    private final Class<T> type;
    private final T empty;

    /**
     * @param data the mod's saved values of each player
     * @param key the value's name, for example {@code skills}
     * @param type the state's class
     * @param empty the state of a player with nothing saved
     */
    public JsonStateStore(PlayerValues data, String key, Class<T> type, T empty) {
        this.data = data;
        this.key = key;
        data.uses(key);
        this.type = type;
        this.empty = empty;
    }

    @Override
    public T load(PlayerId player) {
        Optional<String> json = data.get(player, key);
        if (json.isEmpty()) {
            return empty;
        }
        try {
            T state = GSON.fromJson(json.get(), type);
            if (state != null) {
                return state;
            }
        } catch (JsonParseException | NullPointerException | IllegalArgumentException e) {
            // Falls through: what could not be read is kept below.
        }
        // Keep what could not be read, so the next save does not destroy it.
        data.keepBroken(player, key, json.get());
        return empty;
    }

    @Override
    public void save(PlayerId player, T state) {
        trySave(player, state);
    }

    @Override
    public boolean trySave(PlayerId player, T state) {
        return data.put(player, key, () -> GSON.toJson(state));
    }
}
