package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.ports.IndividualStore;

/** One file per creature, {@code individuals/<id>.json}, so one damaged file cannot stop the others. */
public final class JsonIndividualStore implements IndividualStore {

    public static final SaveFormat FORMAT = SaveFormat.version(1);

    private static final Gson GSON = new Gson();
    private static final String JSON = ".json";

    private final Function<Path, Save> files;
    private final Path folder;
    private final BiConsumer<String, Throwable> errors;
    private final Map<UUID, Save> saves = new ConcurrentHashMap<>();
    private final Set<UUID> broken = new HashSet<>();

    public JsonIndividualStore(Function<Path, Save> files, Path folder, BiConsumer<String, Throwable> errors) {
        this.files = files;
        this.folder = folder;
        this.errors = errors;
    }

    @Override
    public synchronized List<Individual> load() {
        broken.clear();
        List<Individual> read = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return read;
        }
        try (Stream<Path> found = Files.list(folder)) {
            // A damaged file is moved aside by the save and keeps its id in front of the new name, so it is still
            // counted after the next restart.
            found.forEach(file -> {
                String name = file.getFileName().toString();
                id(name).ifPresent(id -> {
                    if (name.equals(id + JSON)) {
                        read(id).ifPresentOrElse(read::add, () -> broken.add(id));
                    } else {
                        broken.add(id);
                    }
                });
            });
        } catch (IOException e) {
            errors.accept("Could not list the creatures in " + folder, e);
        }
        read.removeIf(individual -> broken.contains(individual.id()));
        return read;
    }

    private Optional<Individual> read(UUID id) {
        try {
            return save(id).read().map(json -> {
                Individual found = GSON.fromJson(json, Individual.class);
                return found.id().equals(id) ? found : null;
            });
        } catch (RuntimeException e) {
            errors.accept("Could not read " + file(id) + "; it is left as it is", e);
            return Optional.empty();
        }
    }

    private static Optional<UUID> id(String name) {
        try {
            return name.length() < 36 ? Optional.empty() : Optional.of(UUID.fromString(name.substring(0, 36)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private Path file(UUID id) {
        return folder.resolve(id + JSON);
    }

    private Save save(UUID id) {
        return saves.computeIfAbsent(id, key -> files.apply(file(key)));
    }

    @Override
    public synchronized Set<UUID> broken() {
        return Set.copyOf(broken);
    }

    @Override
    public synchronized boolean save(Individual individual) {
        return !broken.contains(individual.id())
                && SavedJson.write(
                        save(individual.id()), GSON.toJson(individual), "a creature", file(individual.id()), errors);
    }

    @Override
    public synchronized boolean delete(UUID id) {
        if (broken.contains(id)) {
            return false;
        }
        try {
            Files.deleteIfExists(file(id));
            saves.remove(id);
            return true;
        } catch (IOException e) {
            errors.accept("Could not delete " + file(id), e);
            return false;
        }
    }
}
