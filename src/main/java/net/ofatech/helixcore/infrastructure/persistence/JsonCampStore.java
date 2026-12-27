package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.ports.CampStore;

/**
 * One file per camp, {@code tribes/<id>.json}. A file that cannot be read, or is newer, is never written or deleted.
 *
 * <p>The files are read once; from then on this is the one list of camps, changed by what is saved and deleted here.
 */
public final class JsonCampStore implements CampStore {

    public static final SaveFormat FORMAT =
            SaveFormat.version(4).upgrade(1, old -> old).upgrade(2, old -> old).upgrade(3, old -> old);

    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(
                    Duration.class,
                    new TypeAdapter<Duration>() {
                        @Override
                        public void write(JsonWriter out, Duration value) throws IOException {
                            out.value(value.toMillis());
                        }

                        @Override
                        public Duration read(JsonReader in) throws IOException {
                            return Duration.ofMillis(in.nextLong());
                        }
                    }.nullSafe())
            .create();
    private static final String JSON = ".json";
    static final Duration LIST_AGAIN = Duration.ofMinutes(1);

    interface Listing {
        Stream<Path> list(Path folder) throws IOException;
    }

    private final Function<Path, Save> files;
    private final Path folder;
    private final BiConsumer<String, Throwable> errors;
    private final Map<UUID, Save> saves = new ConcurrentHashMap<>();
    private final Set<UUID> broken = new HashSet<>();
    // The befriended camps' groups, asked on every hit on a camp member and so without the lock a write holds.
    private final Map<UUID, Tied> ties = new ConcurrentHashMap<>();

    private record Tied(String group, String kind, int members) {}
    // Null until the files have been listed.
    private Map<UUID, Camp> camps;
    private final InstantSource time;
    private final Listing listing;
    // Set while the folder cannot be listed: when to try again.
    private Instant listAgain;
    // Set after a failed save, so that a lasting failure is reported once.
    private boolean failing;

    public JsonCampStore(
            Function<Path, Save> files, Path folder, BiConsumer<String, Throwable> errors, InstantSource time) {
        this(files, folder, errors, time, Files::list);
    }

    JsonCampStore(
            Function<Path, Save> files,
            Path folder,
            BiConsumer<String, Throwable> errors,
            InstantSource time,
            Listing listing) {
        this.time = time;
        this.listing = listing;
        this.files = files;
        this.folder = folder;
        this.errors = errors;
    }

    @Override
    public synchronized List<Camp> load() {
        if (camps == null && (listAgain == null || !time.instant().isBefore(listAgain))) {
            read();
        }
        return camps == null ? List.of() : List.copyOf(camps.values());
    }

    @Override
    public synchronized boolean readable() {
        load();
        return camps != null;
    }

    /** The group that befriended a camp, among the camps read so far. */
    public Optional<String> tiedTo(UUID camp) {
        return Optional.ofNullable(ties.get(camp)).map(Tied::group);
    }

    /** The members of the camps a group befriended, among those read so far and of a kind that runs. */
    public int tiedMembers(String group, Predicate<String> runs) {
        return ties.values().stream()
                .filter(tied -> tied.group().equals(group) && runs.test(tied.kind()))
                .mapToInt(Tied::members)
                .sum();
    }

    private void note(Camp camp) {
        if (camp.tie() == null) {
            ties.remove(camp.id());
        } else {
            ties.put(
                    camp.id(),
                    new Tied(camp.tie().group(), camp.kind(), camp.members().size()));
        }
    }

    private void read() {
        broken.clear();
        Map<UUID, Camp> read = new LinkedHashMap<>();
        if (!Files.isDirectory(folder)) {
            camps = read;
            return;
        }
        try (Stream<Path> found = listing.list(folder)) {
            found.forEach(file -> {
                String name = file.getFileName().toString();
                if (name.length() != 36 + JSON.length() || !name.endsWith(JSON)) {
                    return;
                }
                UUID id;
                try {
                    id = UUID.fromString(name.substring(0, 36));
                } catch (IllegalArgumentException e) {
                    return;
                }
                Camp camp = read(id);
                if (camp == null) {
                    broken.add(id);
                } else {
                    read.put(id, camp);
                    note(camp);
                }
            });
        } catch (IOException | UncheckedIOException e) {
            if (listAgain == null) {
                errors.accept("Could not list the camps in " + folder + "; trying again every minute", e);
            }
            listAgain = time.instant().plus(LIST_AGAIN);
            return;
        }
        listAgain = null;
        camps = read;
    }

    private Camp read(UUID id) {
        try {
            Camp camp =
                    save(id).read().map(json -> GSON.fromJson(json, Camp.class)).orElse(null);
            // The world may have been saved earlier than this file, so what was cut is looked at again.
            return camp != null && camp.id().equals(id) ? camp.restarted() : null;
        } catch (RuntimeException e) {
            errors.accept("Could not read " + file(id) + "; it is left as it is", e);
            return null;
        }
    }

    @Override
    public synchronized boolean save(Camp camp) {
        load();
        if (camps == null || broken.contains(camp.id())) {
            return false;
        }
        BiConsumer<String, Throwable> report = failing ? (message, error) -> {} : errors;
        failing = !SavedJson.write(save(camp.id()), GSON.toJson(camp), "a camp", file(camp.id()), report);
        if (failing) {
            return false;
        }
        camps.put(camp.id(), camp);
        note(camp);
        return true;
    }

    @Override
    public synchronized void keep(Camp camp) {
        if (camps != null && camps.replace(camp.id(), camp) != null) {
            note(camp);
        }
    }

    @Override
    public synchronized boolean delete(UUID id) {
        load();
        if (camps == null || broken.contains(id)) {
            return false;
        }
        try {
            Files.deleteIfExists(file(id));
            saves.remove(id);
            camps.remove(id);
            ties.remove(id);
            return true;
        } catch (IOException e) {
            errors.accept("Could not delete " + file(id), e);
            return false;
        }
    }

    private Path file(UUID id) {
        return folder.resolve(id + JSON);
    }

    private Save save(UUID id) {
        return saves.computeIfAbsent(id, key -> files.apply(file(key)));
    }
}
