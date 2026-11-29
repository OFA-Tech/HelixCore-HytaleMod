package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.api.PlayerDataApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Genome;
import net.ofatech.helixcore.domain.ports.GeneticsStore;

/** Keeps each character's genetics as one JSON value in ControlCore's player data. */
public final class JsonGeneticsStore implements GeneticsStore {

    private static final String MOD = "helixcore";
    private static final String KEY = "genetics";
    private static final Gson GSON = new Gson();

    private final PlayerDataApi data;

    public JsonGeneticsStore(PlayerDataApi data) {
        this.data = data;
    }

    /** {@code genome} holds the two allele ids of each gene; {@code sire} and {@code race} may be absent. */
    private record Saved(
            Map<String, List<String>> genome,
            Map<String, String> expression,
            List<String> revealed,
            String sire,
            String race) {}

    @Override
    public GeneticState load(PlayerId player) {
        Optional<String> json = data.get(player, MOD, KEY);
        if (json.isEmpty()) {
            return GeneticState.EMPTY;
        }
        try {
            Saved saved = GSON.fromJson(json.get(), Saved.class);
            Map<String, Genome.Pair> pairs = new HashMap<>();
            saved.genome().forEach((gene, alleles) -> pairs.put(gene, new Genome.Pair(alleles.get(0), alleles.get(1))));
            Map<String, Expression> expression = new HashMap<>();
            saved.expression().forEach((gene, state) -> expression.put(gene, Expression.valueOf(state)));
            return new GeneticState(
                    new Genome(pairs),
                    expression,
                    Set.copyOf(saved.revealed()),
                    Optional.ofNullable(saved.sire()).map(UUID::fromString),
                    Optional.ofNullable(saved.race()));
        } catch (JsonParseException | NullPointerException | IllegalArgumentException | IndexOutOfBoundsException e) {
            // Keep what could not be read, so the next save does not destroy it.
            data.put(player, MOD, KEY + ".broken", json.get());
            return GeneticState.EMPTY;
        }
    }

    @Override
    public void save(PlayerId player, GeneticState state) {
        Map<String, List<String>> genome = new HashMap<>();
        state.genome().pairs().forEach((gene, pair) -> genome.put(gene, List.of(pair.first(), pair.second())));
        Map<String, String> expression = new HashMap<>();
        state.expression().forEach((gene, value) -> expression.put(gene, value.name()));
        data.put(
                player,
                MOD,
                KEY,
                GSON.toJson(new Saved(
                        genome,
                        expression,
                        List.copyOf(state.revealed()),
                        state.sire().map(UUID::toString).orElse(null),
                        state.race().orElse(null))));
    }
}
