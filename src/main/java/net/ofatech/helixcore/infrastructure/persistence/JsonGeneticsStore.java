package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Genome;
import net.ofatech.helixcore.domain.ports.GeneticsStore;

/** Keeps each character's genetics as one JSON value among the player's saved values. */
public final class JsonGeneticsStore implements GeneticsStore {

    private static final String KEY = "genetics";
    private static final Gson GSON = new Gson();

    private final PlayerValues data;

    public JsonGeneticsStore(PlayerValues data) {
        this.data = data;
    }

    /** {@code genome} holds the two allele ids of each gene; {@code sire} and {@code race} may be absent. */
    private record Saved(
            Map<String, List<String>> genome,
            Map<String, String> expression,
            List<String> revealed,
            String sire,
            String race,
            Map<String, List<String>> originals) {}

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
            return new GeneticState(
                    new Genome(pairs),
                    expression,
                    Set.copyOf(saved.revealed()),
                    Optional.ofNullable(saved.sire()).map(UUID::fromString),
                    Optional.ofNullable(saved.race()),
                    originals);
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
                GSON.toJson(new Saved(
                        genome,
                        expression,
                        List.copyOf(state.revealed()),
                        state.sire().map(UUID::toString).orElse(null),
                        state.race().orElse(null),
                        originals.isEmpty() ? null : originals)));
    }
}
