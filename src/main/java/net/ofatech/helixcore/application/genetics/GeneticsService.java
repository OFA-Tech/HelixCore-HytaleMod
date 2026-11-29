package net.ofatech.helixcore.application.genetics;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.random.RandomGenerator;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.domain.model.genetics.Gene;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Genome;
import net.ofatech.helixcore.domain.model.genetics.Genomes;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.ports.GeneticsStore;
import net.ofatech.helixcore.domain.ports.PlayerFacts;

public final class GeneticsService implements GeneticsApi {

    /** The name genetics uses as a source of powers. */
    public static final String SOURCE = "genes";

    private final GeneticsStore store;
    private final PowersApi powers;
    private final PlayerFacts facts;
    private final RandomGenerator random;
    private final Clock clock;
    private final Map<String, Gene> genes = new ConcurrentHashMap<>();
    private final Map<String, Species> species = new ConcurrentHashMap<>();
    private final Map<String, Race> races = new ConcurrentHashMap<>();
    private final Map<PlayerId, GeneticState> states = new ConcurrentHashMap<>();
    private final Map<PlayerId, Map<String, Temporary>> temporary = new ConcurrentHashMap<>();
    private final List<GeneTrigger> triggers = new CopyOnWriteArrayList<>();
    /** What triggers currently hold each gene at, by player then gene id; rebuilt every tick, never saved. */
    private final Map<PlayerId, Map<String, Expression>> triggered = new ConcurrentHashMap<>();

    private record Temporary(Expression state, Instant until) {}

    public GeneticsService(
            GeneticsStore store, PowersApi powers, PlayerFacts facts, RandomGenerator random, Clock clock) {
        this.facts = facts;
        this.store = store;
        this.powers = powers;
        this.random = random;
        this.clock = clock;
    }

    @Override
    public void register(Gene gene) {
        genes.put(Guard.notNull(gene, "gene").id(), gene);
    }

    @Override
    public void register(Species kind) {
        species.put(Guard.notNull(kind, "species").id(), kind);
    }

    @Override
    public void register(Race race) {
        races.put(Guard.notNull(race, "race").id(), race);
    }

    @Override
    public void register(GeneTrigger trigger) {
        triggers.add(Guard.notNull(trigger, "trigger"));
    }

    public List<Race> races() {
        return races.values().stream()
                .sorted((a, b) -> a.name().compareTo(b.name()))
                .toList();
    }

    /**
     * Lets a player pick their own race, once: only a character with no DNA yet may.
     *
     * @param player the player
     * @param raceId the race's id
     * @return one line to show the player
     */
    public synchronized String pick(PlayerId player, String raceId) {
        return pick(player, raceId, Map.of());
    }

    /**
     * As {@link #pick(PlayerId, String)}, with the allele picked for each gene the race lets players choose.
     *
     * @return one line to show the player
     */
    public synchronized String pick(PlayerId player, String raceId, Map<String, String> choices) {
        if (!of(player).genome().pairs().isEmpty()) {
            return "Your character already has its DNA.";
        }
        Result<Genome> assigned = assign(player, raceId, choices);
        return assigned.isSuccess()
                ? "You are now of the race " + races.get(raceId).name() + "."
                : assigned.error().description();
    }

    @Override
    public synchronized Result<Genome> assign(PlayerId player, String raceId, Map<String, String> choices) {
        Race race = raceId == null ? null : races.get(raceId);
        if (race == null) {
            return Result.failure(Error.notFound("Genetics.UnknownRace", "There is no race " + raceId + "."));
        }
        return Genomes.roll(race, choices, random).onSuccess(genome -> {
            temporary.remove(player);
            change(player, new GeneticState(genome, Map.of(), Set.of(), Optional.empty(), Optional.of(race.id())));
        });
    }

    @Override
    public synchronized Result<Expression> express(PlayerId player, String geneId, Expression state) {
        return carried(player, geneId).map(gene -> {
            change(player, of(player).withExpression(geneId, state));
            return state;
        });
    }

    @Override
    public synchronized Result<Expression> expressFor(PlayerId player, String geneId, Expression state, Duration time) {
        return carried(player, geneId).map(gene -> {
            temporary
                    .computeIfAbsent(player, id -> new HashMap<>())
                    .put(geneId, new Temporary(state, clock.instant().plus(time)));
            sync(player);
            return state;
        });
    }

    @Override
    public synchronized void reveal(PlayerId player, String geneId) {
        if (of(player).genome().pairs().containsKey(geneId)) {
            change(player, of(player).withRevealed(geneId));
        }
    }

    @Override
    public synchronized Result<Genome> mutate(PlayerId player, String geneId, String first, String second) {
        Gene gene = geneId == null ? null : genes.get(geneId);
        if (gene == null) {
            return Result.failure(Error.notFound("Genetics.UnknownGene", "There is no gene " + geneId + "."));
        }
        for (String allele : new String[] {first, second}) {
            if (allele == null || gene.allele(allele).isEmpty()) {
                return Result.failure(
                        Error.notFound("Genetics.UnknownAllele", "Gene " + geneId + " has no allele " + allele + "."));
            }
        }
        Genome next = of(player).genome().with(geneId, new Genome.Pair(first, second));
        change(player, of(player).withGenome(next));
        return Result.success(next);
    }

    @Override
    public synchronized Genome transmit(PlayerId giver, PlayerId receiver, Collection<String> geneIds) {
        Genome next = Genomes.transmit(of(giver).genome(), of(receiver).genome(), geneIds, random);
        change(receiver, of(receiver).withGenome(next).withSire(giver.value()));
        return next;
    }

    @Override
    public synchronized Genome heir(PlayerId mother, PlayerId father) {
        return Genomes.heir(of(mother).genome(), of(father).genome(), random);
    }

    @Override
    public synchronized void adopt(PlayerId player, Genome genome) {
        temporary.remove(player);
        change(
                player,
                new GeneticState(
                        Guard.notNull(genome, "genome"), Map.of(), Set.of(), Optional.empty(), Optional.empty()));
    }

    @Override
    public GeneticState of(PlayerId player) {
        return states.computeIfAbsent(Guard.notNull(player, "player"), store::load);
    }

    @Override
    public synchronized Optional<Expression> expression(PlayerId player, String geneId) {
        Gene gene = genes.get(geneId);
        if (gene == null || !of(player).genome().pairs().containsKey(geneId)) {
            return Optional.empty();
        }
        return Optional.of(current(player).getOrDefault(geneId, gene.initial()));
    }

    @Override
    public Optional<Species> species(PlayerId player) {
        return Species.of(powers.speciesTags(player), species.values());
    }

    @Override
    public synchronized Set<String> visibleGenes(PlayerId player) {
        Set<String> visible = new TreeSet<>(of(player).revealed());
        for (String geneId : of(player).genome().pairs().keySet()) {
            expression(player, geneId)
                    .filter(state -> state != Expression.DORMANT)
                    .ifPresent(state -> visible.add(geneId));
        }
        return visible;
    }

    /** Gives a player who joined what their DNA gives them. */
    public synchronized void load(PlayerId player) {
        sync(player);
    }

    /** Ends temporary expressions whose time is up and checks the triggers; called every second. */
    public synchronized void tick() {
        Instant now = clock.instant();
        for (PlayerId player : states.keySet()) {
            Map<String, Expression> held = new HashMap<>();
            for (GeneTrigger trigger : triggers) {
                if (of(player).genome().pairs().containsKey(trigger.geneId())
                        && trigger.condition().holds(player, facts)) {
                    held.put(trigger.geneId(), trigger.state());
                }
            }
            if (!held.equals(triggered.getOrDefault(player, Map.of()))) {
                triggered.put(player, held);
                sync(player);
            }
        }
        temporary.forEach((player, byGene) -> {
            if (byGene.values().removeIf(entry -> !now.isBefore(entry.until()))) {
                sync(player);
            }
        });
    }

    /** Drops what is kept in memory for a player who left, temporary expressions included. */
    public synchronized void forget(PlayerId player) {
        states.remove(player);
        temporary.remove(player);
        triggered.remove(player);
    }

    private Result<Gene> carried(PlayerId player, String geneId) {
        Gene gene = geneId == null ? null : genes.get(geneId);
        return gene != null && of(player).genome().pairs().containsKey(geneId)
                ? Result.success(gene)
                : Result.failure(Error.notFound(
                        "Genetics.NotCarried", "This character does not carry the gene " + geneId + "."));
    }

    private Map<String, Expression> current(PlayerId player) {
        Map<String, Expression> current = new HashMap<>(of(player).expression());
        // A trigger outranks the saved state; something timed (a potion, a rite) outranks a trigger.
        current.putAll(triggered.getOrDefault(player, Map.of()));
        temporary.getOrDefault(player, Map.of()).forEach((geneId, entry) -> current.put(geneId, entry.state()));
        return current;
    }

    private void change(PlayerId player, GeneticState next) {
        states.put(player, next);
        store.save(player, next);
        sync(player);
    }

    private void sync(PlayerId player) {
        powers.set(
                player,
                SOURCE,
                of(player).genome().phenotype(current(player), id -> Optional.ofNullable(genes.get(id))));
    }
}
