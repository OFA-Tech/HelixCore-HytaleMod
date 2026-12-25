package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.Rival.State;
import net.ofatech.helixcore.domain.ports.RivalStore;

/** Keeps the rivals in one JSON file in the mod's data folder. */
public final class JsonRivalStore implements RivalStore {

    private enum Where {
        AWAY,
        COMING,
        OUT,
        ENDED
    }

    /**
     * @param arrives when it arrives, while it is coming
     * @param body the entity id of its body, while it is out
     */
    private record Saved(
            UUID id,
            UUID player,
            String role,
            String name,
            int level,
            List<String> scars,
            int wins,
            int escapes,
            String lastSeen,
            Where state,
            String arrives,
            UUID body,
            boolean fought) {}

    private static final Gson GSON = new Gson();

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    private boolean failing;

    public JsonRivalStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
    }

    @Override
    public Collection<Rival> load() {
        return JsonEntries.read(save, file, "rival", JsonRivalStore::read, errors);
    }

    @Override
    public synchronized boolean save(Collection<Rival> rivals) {
        List<Saved> all = rivals.stream().map(JsonRivalStore::saved).toList();
        // Reported once per outage: a failed write is tried again every few seconds.
        boolean done =
                SavedJson.write(save, GSON.toJson(all), "the rivals", file, failing ? (message, cause) -> {} : errors);
        failing = !done;
        return done;
    }

    private static Rival read(JsonElement entry) {
        Saved saved = GSON.fromJson(entry, Saved.class);
        State state = switch (Guard.notNull(saved.state(), "state")) {
            case AWAY -> new State.Away();
            case COMING -> new State.Coming(Instant.parse(Guard.notNull(saved.arrives(), "arrives")));
            case OUT -> new State.Out(Guard.notNull(saved.body(), "body"), saved.fought());
            case ENDED -> new State.Ended();
        };
        return new Rival(
                saved.id(),
                PlayerId.of(saved.player()),
                saved.role(),
                saved.name(),
                saved.level(),
                saved.scars(),
                saved.wins(),
                saved.escapes(),
                Instant.parse(Guard.notNull(saved.lastSeen(), "lastSeen")),
                state);
    }

    private static Saved saved(Rival rival) {
        Where where = switch (rival.state()) {
            case State.Away away -> Where.AWAY;
            case State.Coming coming -> Where.COMING;
            case State.Out out -> Where.OUT;
            case State.Ended ended -> Where.ENDED;
        };
        State.Out out = rival.state() instanceof State.Out visit ? visit : null;
        return new Saved(
                rival.id(),
                rival.player().value(),
                rival.role(),
                rival.name(),
                rival.level(),
                rival.scars(),
                rival.wins(),
                rival.escapes(),
                rival.lastSeen().toString(),
                where,
                rival.state() instanceof State.Coming coming ? coming.arrives().toString() : null,
                out == null ? null : out.body(),
                out != null && out.fought());
    }
}
