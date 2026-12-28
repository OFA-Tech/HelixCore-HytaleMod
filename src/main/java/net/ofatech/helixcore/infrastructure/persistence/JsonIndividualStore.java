package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.IndividualStore;

/** One file per creature, {@code individuals/<id>.json}, so one damaged file cannot stop the others. */
public final class JsonIndividualStore implements IndividualStore {

    public static final SaveFormat FORMAT = SaveFormat.version(7)
            .upgrade(1, old -> old)
            .upgrade(2, old -> old)
            .upgrade(3, old -> old)
            .upgrade(4, old -> old)
            .upgrade(5, old -> old)
            .upgrade(6, old -> old);

    private static final Gson GSON = SavedJson.GSON;
    private static final String JSON = ".json";

    private final Function<Path, Save> files;
    private final Path folder;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;
    private final Map<UUID, Save> saves = new ConcurrentHashMap<>();
    private final Map<UUID, Owner> broken = new HashMap<>();
    // Ended records, which stay on disk only for the gear still in them.
    private final Set<UUID> ended = new HashSet<>();
    // The gear of each saved record and the numbers of its gear moves that are not closed yet.
    private final Map<UUID, Kept> kept = new HashMap<>();
    private Predicate<UUID> gearOnItsWay = id -> false;

    private record Kept(String group, List<Stored> gear, Set<Long> moves) {}

    // Read without the lock, which is held while a file is written.
    private volatile Map<UUID, Owner> damaged = Map.of();

    interface Listing {
        Stream<Path> list(Path folder) throws IOException;
    }

    private final Listing listing;
    private boolean whole = true;
    private boolean loaded;

    public JsonIndividualStore(Function<Path, Save> files, Path folder, BiConsumer<String, Throwable> errors) {
        this(files, folder, errors, Files::list);
    }

    JsonIndividualStore(
            Function<Path, Save> files, Path folder, BiConsumer<String, Throwable> errors, Listing listing) {
        this.listing = listing;
        this.files = files;
        this.folder = folder;
        this.errors = errors;
        saving = new Saving(errors);
    }

    @Override
    public synchronized boolean whole() {
        return whole;
    }

    @Override
    public synchronized List<Individual> load() {
        broken.clear();
        ended.clear();
        kept.clear();
        whole = true;
        loaded = true;
        List<Individual> read = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return read;
        }
        // The record's own file decides. Without it, only the file a damaged one was moved aside to stands for it:
        // copies from before a format change, halfway writes and an admin's backups mean nothing.
        Set<UUID> present = new HashSet<>();
        Map<UUID, Path> aside = new HashMap<>();
        try (Stream<Path> found = listing.list(folder)) {
            found.forEach(file -> {
                String name = file.getFileName().toString();
                id(name).ifPresent(id -> {
                    if (name.equals(id + JSON)) {
                        present.add(id);
                    } else if (name.startsWith(id + JSON + ".broken-")) {
                        aside.put(id, file);
                    }
                });
            });
        } catch (IOException | UncheckedIOException e) {
            whole = false;
            errors.accept("Could not list the creatures in " + folder, e);
        }
        for (UUID id : present) {
            read(id).ifPresentOrElse(
                            one -> {
                                if (!ended.contains(id)) {
                                    read.add(one);
                                }
                            },
                            () -> {
                                // Reading may just now have moved the file aside, after the folder was listed.
                                Path moved = Files.exists(file(id)) ? aside.get(id) : movedAside(id);
                                broken.put(id, owner(file(id), moved));
                            });
        }
        aside.forEach((id, file) -> {
            if (!present.contains(id)) {
                broken.put(id, owner(file, null));
            }
        });
        damaged = Map.copyOf(broken);
        return read;
    }

    private Path movedAside(UUID id) {
        try (Stream<Path> found = Files.list(folder)) {
            return found.filter(file -> file.getFileName().toString().startsWith(id + JSON + ".broken-"))
                    .max(Path::compareTo)
                    .orElse(null);
        } catch (IOException | UncheckedIOException e) {
            errors.accept("Could not list the creatures in " + folder, e);
            return null;
        }
    }

    private static final Pattern PLAYER = Pattern.compile("\\\\?\"owner\\\\?\"\\s*:\\s*\\\\?\"([0-9a-fA-F-]{36})");
    private static final Pattern SUMMON = Pattern.compile("\\\\?\"summonId\\\\?\"\\s*:\\s*\\\\?\"([^\"\\\\]+)");

    private static final Pattern ROLE = Pattern.compile("\\\\?\"role\\\\?\"\\s*:\\s*\\\\?\"([^\"\\\\]+)");

    // Read from the text itself, so that a file that is cut off or newer can still say it. Reading a damaged file may
    // have moved it aside by now.
    private static Owner owner(Path file, Path otherwise) {
        try {
            Path from = Files.exists(file) || otherwise == null ? file : otherwise;
            String text = Files.readString(from);
            Matcher player = PLAYER.matcher(text);
            Matcher summon = SUMMON.matcher(text);
            Matcher role = ROLE.matcher(text);
            return new Owner(
                    player.find() ? UUID.fromString(player.group(1)) : null,
                    summon.find() ? summon.group(1) : null,
                    role.find() ? role.group(1) : null);
        } catch (IOException | IllegalArgumentException e) {
            return new Owner(null, null);
        }
    }

    private Optional<Individual> read(UUID id) {
        try {
            return save(id).read().map(json -> {
                Individual found = parse(json);
                if (!found.id().equals(id)) {
                    return null;
                }
                JsonObject saved = JsonParser.parseString(json).getAsJsonObject();
                if (saved.has("ended")) {
                    ended.add(id);
                }
                Set<Long> moves = new HashSet<>();
                if (saved.has("gearMoves")) {
                    saved.getAsJsonArray("gearMoves").forEach(number -> moves.add(number.getAsLong()));
                }
                kept.put(id, new Kept(found.group(), found.gear(), moves));
                return found;
            });
        } catch (RuntimeException e) {
            errors.accept("Could not read " + file(id) + "; it is left as it is", e);
            return Optional.empty();
        }
    }

    @Override
    public synchronized Optional<Individual> find(UUID id) {
        return read(id);
    }

    @Override
    public synchronized boolean ended(UUID id) {
        return ended.contains(id);
    }

    @Override
    public synchronized Set<UUID> endedIds() {
        return Set.copyOf(ended);
    }

    @Override
    public synchronized Optional<Set<String>> groupsWithGear() {
        if (!loaded || !whole || !broken.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(kept.values().stream()
                .filter(one -> one.group() != null && !one.gear().isEmpty())
                .map(Kept::group)
                .collect(Collectors.toSet()));
    }

    // Level and memory are written as on a body, by the same code.
    private static Individual parse(String json) {
        JsonObject saved = JsonParser.parseString(json).getAsJsonObject();
        var lived = saved.remove("lived");
        var diedAt = saved.remove("diedAt");
        Individual found = GSON.fromJson(saved, Individual.class);
        if (diedAt != null) {
            found = found.died(Instant.parse(diedAt.getAsString()));
        }
        if (lived == null) {
            return found;
        }
        CreatureSave read = CreatureSave.read(lived.toString(), (message, error) -> {});
        if (!read.readable()) {
            throw new IllegalArgumentException("Level and memory cannot be read");
        }
        return found.living(read.lived());
    }

    private static String text(Individual individual, boolean over, Set<Long> moves) {
        // Gson cannot write an Instant by itself.
        JsonObject next = GSON.toJsonTree(individual.living(null).died(null)).getAsJsonObject();
        if (individual.gear().isEmpty()) {
            next.remove("gear");
        }
        if (over) {
            next.addProperty("ended", true);
        }
        if (!moves.isEmpty()) {
            next.add("gearMoves", GSON.toJsonTree(moves));
        }
        if (individual.diedAt() != null) {
            next.addProperty("diedAt", individual.diedAt().toString());
        }
        Individual.Lived lived = individual.lived();
        if (lived != null) {
            next.add(
                    "lived",
                    JsonParser.parseString(CreatureSave.read("", (message, error) -> {})
                            .with(lived)
                            .text()));
        }
        return next.toString();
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
    public Map<UUID, Owner> broken() {
        return damaged;
    }

    @Override
    public synchronized boolean save(Individual individual) {
        UUID id = individual.id();
        if (broken.containsKey(id) || ended.contains(id)) {
            return false;
        }
        // The caller's copy may be older than the last gear move.
        Kept known = kept.get(id);
        return known == null
                ? write(individual, false, Set.of())
                : write(individual.withGear(known.gear()), false, known.moves());
    }

    @Override
    public synchronized boolean moveGear(UUID id, long move, Stored item, boolean in) {
        if (broken.containsKey(id)) {
            return false;
        }
        Optional<Individual> found = read(id);
        if (found.isEmpty()) {
            return false;
        }
        Set<Long> moves = new HashSet<>(kept.get(id).moves());
        if (!moves.add(move)) {
            return true;
        }
        List<Stored> gear = new ArrayList<>(found.get().gear());
        if (in) {
            gear.add(item);
        } else {
            gear.remove(item);
        }
        // An ended record stays ended: its gear waits in the file until it is collected.
        return write(found.get().withGear(gear), ended.contains(id), moves);
    }

    @Override
    public synchronized void forgetGearMove(UUID id, long move) {
        if (broken.containsKey(id)) {
            return;
        }
        read(id).ifPresent(found -> {
            Set<Long> moves = new HashSet<>(kept.get(id).moves());
            if (moves.remove(move)) {
                write(found, ended.contains(id), moves);
            }
        });
    }

    @Override
    public synchronized void keepWhile(Predicate<UUID> gearOnItsWay) {
        this.gearOnItsWay = gearOnItsWay;
    }

    private boolean write(Individual individual, boolean over, Set<Long> moves) {
        UUID id = individual.id();
        if (!saving.write(save(id), () -> text(individual, over, moves), "a creature", file(id))) {
            return false;
        }
        kept.put(id, new Kept(individual.group(), individual.gear(), Set.copyOf(moves)));
        return true;
    }

    @Override
    public boolean kept() {
        return saving.kept();
    }

    @Override
    public synchronized boolean delete(UUID id) {
        if (broken.containsKey(id)) {
            return false;
        }
        if (Files.exists(file(id))) {
            Optional<Individual> saved = read(id);
            if (saved.isEmpty()) {
                return false;
            }
            if (!saved.get().gear().isEmpty() || gearOnItsWay.test(id)) {
                if (!write(saved.get(), true, kept.get(id).moves())) {
                    return false;
                }
                ended.add(id);
                return true;
            }
        }
        try {
            Files.deleteIfExists(file(id));
            saving.forget(file(id));
            saves.remove(id);
            kept.remove(id);
            ended.remove(id);
            return true;
        } catch (IOException e) {
            errors.accept("Could not delete " + file(id), e);
            return false;
        }
    }
}
