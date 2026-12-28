package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Genome;
import net.ofatech.helixcore.domain.ports.GeneticsStore;

/** Keeps each character's genetics as one JSON value among the player's saved values. */
public final class JsonGeneticsStore implements GeneticsStore {

    private static final String KEY = "genetics";
    private static final Gson GSON = SavedJson.GSON;

    private final PlayerValues data;
    private final Save index;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    private final Saving saving;
    // Who was sired by whom, so that offline players are found without reading everyone each time.
    private final Map<UUID, Set<UUID>> sired = new HashMap<>();
    private boolean scanned;

    /** Without a lineage file: whom a player sired is only known until the server stops. */
    public JsonGeneticsStore(PlayerValues data) {
        this(data, null, null, (what, error) -> {});
    }

    public JsonGeneticsStore(PlayerValues data, Save index, Path file, BiConsumer<String, Throwable> errors) {
        this.data = data;
        data.uses(KEY);
        this.index = index;
        this.file = file;
        this.errors = errors;
        saving = new Saving(errors);
        if (index != null) {
            SavedJson.dropEmpty(file, errors);
            index.read().ifPresent(this::readIndex);
        }
    }

    private record Index(boolean scanned, Map<UUID, Set<UUID>> sired) {}

    private void readIndex(String json) {
        try {
            Index saved = GSON.fromJson(json, new TypeToken<Index>() {});
            saved.sired().forEach((sire, children) -> sired.put(sire, new HashSet<>(children)));
            scanned = saved.scanned();
        } catch (JsonParseException | NullPointerException e) {
            // It only repeats what the players' own values say, so it is built again.
            errors.accept("Could not read " + file, e);
        }
    }

    private void writeIndex() {
        if (index != null) {
            saving.write(index, () -> GSON.toJson(new Index(scanned, sired)), "who sired whom", file);
        }
    }

    private synchronized void note(PlayerId child, Optional<UUID> sire) {
        if (sire.isPresent()
                && sired.computeIfAbsent(sire.get(), id -> new HashSet<>()).add(child.value())) {
            writeIndex();
        }
    }

    @Override
    public synchronized Set<PlayerId> sired(PlayerId sire, Supplier<Collection<PlayerId>> everyone) {
        if (!scanned) {
            Collection<PlayerId> players = everyone.get();
            players.forEach(this::load);
            // An empty list means the players are not known yet, so it is asked again.
            if (!players.isEmpty()) {
                scanned = true;
                writeIndex();
            }
        }
        return sired.getOrDefault(sire.value(), Set.of()).stream()
                .map(PlayerId::of)
                .collect(Collectors.toSet());
    }

    /** {@code genome} holds the two allele ids of each gene; {@code sire} and {@code race} may be absent. */
    private record Saved(
            Map<String, List<String>> genome,
            Map<String, String> expression,
            List<String> revealed,
            String sire,
            String race,
            Map<String, List<String>> originals,
            Boolean human) {}

    @Override
    public GeneticState load(PlayerId player) {
        Optional<String> json = data.get(player, KEY);
        if (json.isEmpty()) {
            return GeneticState.EMPTY;
        }
        try {
            Saved saved = GSON.fromJson(json.get(), Saved.class);
            Map<String, Genome.Pair> pairs = new HashMap<>();
            saved.genome().forEach((gene, alleles) -> pairs.put(gene, new Genome.Pair(alleles.get(0), alleles.get(1))));
            Map<String, Expression> expression = new HashMap<>();
            saved.expression().forEach((gene, state) -> expression.put(gene, Expression.valueOf(state)));
            Map<String, Genome.Pair> originals = new HashMap<>();
            if (saved.originals() != null) {
                saved.originals()
                        .forEach((gene, alleles) ->
                                originals.put(gene, new Genome.Pair(alleles.get(0), alleles.get(1))));
            }
            GeneticState state = new GeneticState(
                    new Genome(pairs),
                    expression,
                    Set.copyOf(saved.revealed()),
                    Optional.ofNullable(saved.sire()).map(UUID::fromString),
                    Optional.ofNullable(saved.race()),
                    originals,
                    Boolean.TRUE.equals(saved.human()));
            note(player, state.sire());
            return state;
        } catch (JsonParseException | NullPointerException | IllegalArgumentException | IndexOutOfBoundsException e) {
            // Keep what could not be read, so the next save does not destroy it.
            data.keepBroken(player, KEY, json.get());
            return GeneticState.EMPTY;
        }
    }

    @Override
    public void save(PlayerId player, GeneticState state) {
        Map<String, List<String>> genome = new HashMap<>();
        state.genome().pairs().forEach((gene, pair) -> genome.put(gene, List.of(pair.first(), pair.second())));
        Map<String, String> expression = new HashMap<>();
        state.expression().forEach((gene, value) -> expression.put(gene, value.name()));
        Map<String, List<String>> originals = new HashMap<>();
        state.originals().forEach((gene, pair) -> originals.put(gene, List.of(pair.first(), pair.second())));
        data.put(
                player,
                KEY,
                () -> GSON.toJson(new Saved(
                        genome,
                        expression,
                        List.copyOf(state.revealed()),
                        state.sire().map(UUID::toString).orElse(null),
                        state.race().orElse(null),
                        originals.isEmpty() ? null : originals,
                        state.human() ? true : null)));
        note(player, state.sire());
    }
}
