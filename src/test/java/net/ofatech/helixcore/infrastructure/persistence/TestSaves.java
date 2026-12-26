package net.ofatech.helixcore.infrastructure.persistence;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.infrastructure.persistence.DiskSaveFiles;
import net.ofatech.controlcore.infrastructure.persistence.GsonSaveText;

/** ControlCore's own save code, with the players' values in memory. */
public final class TestSaves {

    /** Players who were told that nothing is being kept. */
    final List<PlayerId> refused = new ArrayList<>();

    private final Map<PlayerId, Map<String, String>> values = new HashMap<>();
    private PlayerData data;
    private SavesService saves = start();

    /** Forgets everything but what was saved, as a server restart does. */
    void restart() {
        saves = start();
    }

    public PlayerValues players() {
        return new PlayerValues(
                (player, key) -> saves.player(player, "helixcore", key, SavedJson.FORMAT), refused::add);
    }

    public SavesService service() {
        return saves;
    }

    public PlayerData data() {
        return data;
    }

    public Save file(Path file, SaveFormat format) {
        return saves.file("helixcore", file, format);
    }

    Save player(PlayerId player, String key, SaveFormat format) {
        return saves.player(player, "helixcore", key, format);
    }

    int damaged() {
        return saves.damagedSaves().size();
    }

    public void put(PlayerId player, String key, String text) {
        of(player).put("mod:helixcore:" + key, text);
    }

    String get(PlayerId player, String key) {
        return of(player).get("mod:helixcore:" + key);
    }

    /** Every value there is, copies included. */
    public List<String> all() {
        return values.values().stream().flatMap(each -> each.values().stream()).toList();
    }

    private Map<String, String> of(PlayerId player) {
        return values.computeIfAbsent(player, same -> new HashMap<>());
    }

    private SavesService start() {
        Log log = new Log() {
            @Override
            public void debug(String message) {}

            @Override
            public void info(String message) {}

            @Override
            public void warn(String message) {}

            @Override
            public void error(String message, Throwable cause) {}
        };
        data = new PlayerData() {
            @Override
            public Optional<String> get(PlayerId player, String key) {
                return Optional.ofNullable(of(player).get(key));
            }

            @Override
            public void put(PlayerId player, String key, String value) {
                of(player).put(key, value);
            }

            @Override
            public void remove(PlayerId player, String key) {
                of(player).remove(key);
            }

            @Override
            public boolean writable() {
                return true;
            }

            @Override
            public boolean flush() {
                return true;
            }

            @Override
            public Map<PlayerId, Map<String, String>> all() {
                return values;
            }

            @Override
            public java.util.Set<String> keys(PlayerId player) {
                return java.util.Set.copyOf(of(player).keySet());
            }
        };
        return new SavesService(new DiskSaveFiles(log), new GsonSaveText(), data, List::of, log);
    }
}
